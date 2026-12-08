package com.feelshorts.tagging;

import com.feelshorts.tagging.TagCallException.Kind;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 호출 재시도. 최대 maxAttempts 번 시도하고(기본 5), 실패할 때마다 backoff 목록의 다음 값만큼 기다린다(기본 5·15·30·60초).
 * 5번째 시도가 실패하면 기다리지 않고 포기한다. 즉 대기는 시도 사이에만 있고 기본값으로 4번, 합계 110초다.
 * 목록이 시도 사이 횟수보다 짧으면 마지막 값을 쓴다. {@link Kind#RETRYABLE} 만 재시도한다.
 */
@Component
public class TagCallRetrier {

    private static final Logger log = LoggerFactory.getLogger(TagCallRetrier.class);

    private final int maxAttempts;
    private final List<Duration> backoff;
    private final Sleeper sleeper;

    public TagCallRetrier(TaggingProperties props, Sleeper sleeper) {
        this.maxAttempts = Math.max(1, props.retry().maxAttempts());
        this.backoff = props.retry().backoff().isEmpty() ? List.of(Duration.ZERO) : props.retry().backoff();
        this.sleeper = sleeper;
    }

    public String call(Supplier<String> call) {
        TagCallException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return call.get();
            } catch (TagCallException e) {
                if (e.kind() != Kind.RETRYABLE) {
                    throw e;
                }
                last = e;
                if (attempt == maxAttempts) {
                    break;
                }
                Duration wait = backoff.get(Math.min(attempt - 1, backoff.size() - 1));
                log.warn("Gemini 호출 실패({}/{}), {}초 뒤 재시도: {}", attempt, maxAttempts, wait.toSeconds(), e.getMessage());
                try {
                    sleeper.sleep(wait);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new TagCallException(Kind.FATAL, "재시도 대기 중 중단됨", ie);
                }
            }
        }
        throw new TagCallException(Kind.RETRYABLE, maxAttempts + "회 시도 후 실패: " + last.getMessage(), last);
    }
}
