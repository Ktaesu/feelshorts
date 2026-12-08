package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feelshorts.tagging.TagCallException.Kind;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 호출 재시도: 5회 시도, 시도 사이 대기 5·15·30·60초. */
class TagCallRetrierTest {

    private static final List<Duration> BACKOFF =
            List.of(Duration.ofSeconds(5), Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60));

    private final TagResponses.RecordingSleeper sleeper = new TagResponses.RecordingSleeper();
    private final TagCallRetrier retrier = new TagCallRetrier(TagResponses.props(false), sleeper);

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void succeedsFirstTimeWithoutWaiting() {
        assertThat(retrier.call(() -> "ok")).isEqualTo("ok");
        assertThat(sleeper.slept).isEmpty();
    }

    @Test
    void succeedsOnFifthAttemptAfterFourWaits() {
        AtomicInteger calls = new AtomicInteger();
        String result = retrier.call(() -> {
            if (calls.incrementAndGet() < 5) throw new TagCallException(Kind.RETRYABLE, "503");
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(calls).hasValue(5);
        assertThat(sleeper.slept).containsExactlyElementsOf(BACKOFF);
    }

    @Test
    void givesUpAfterFiveFailuresAndDoesNotWaitAfterTheLast() {
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> retrier.call(() -> {
            calls.incrementAndGet();
            throw new TagCallException(Kind.RETRYABLE, "Gemini HTTP 503");
        })).isInstanceOfSatisfying(TagCallException.class, e -> {
            assertThat(e.kind()).isEqualTo(Kind.RETRYABLE);
            assertThat(e.getMessage()).contains("5회 시도 후 실패").contains("503");
        });
        assertThat(calls).hasValue(5);
        assertThat(sleeper.slept).containsExactlyElementsOf(BACKOFF); // 4번만 기다림
    }

    @Test
    void permanentErrorIsNotRetried() {
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> retrier.call(() -> {
            calls.incrementAndGet();
            throw new TagCallException(Kind.PERMANENT, "400");
        })).isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.PERMANENT));
        assertThat(calls).hasValue(1);
        assertThat(sleeper.slept).isEmpty();
    }

    @Test
    void fatalErrorIsNotRetried() {
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> retrier.call(() -> {
            calls.incrementAndGet();
            throw new TagCallException(Kind.FATAL, "403");
        })).isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FATAL));
        assertThat(calls).hasValue(1);
    }

    @Test
    void interruptedWhileWaitingBecomesFatalAndKeepsInterruptFlag() {
        TagCallRetrier interrupted = new TagCallRetrier(TagResponses.props(false), d -> {
            throw new InterruptedException();
        });
        assertThatThrownBy(() -> interrupted.call(() -> {
            throw new TagCallException(Kind.RETRYABLE, "503");
        })).isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FATAL));
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }
}
