package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.TestcontainersConfiguration;
import com.feelshorts.tagging.TagCallException.Kind;
import com.feelshorts.tagging.TaggingService.BatchResult;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** 하루 처리량 상한과 영구 실패 연속 시 배치 중단. 가짜 Gemini 호출부만 쓴다 (실제 API 호출 없음). */
@Import({TestcontainersConfiguration.class, TaggingServiceIT.FakeGemini.class})
@SpringBootTest(properties = {"feelshorts.tagging.batch-size=10", "feelshorts.tagging.queue.daily-limit=4"})
class TaggingLimitsIT {

    @Autowired TaggingService service;
    @Autowired VideoRepository videos;
    @Autowired TaggingServiceIT.ScriptedClient client;

    @BeforeEach
    void setUp() {
        videos.deleteAll();
        client.reset();
    }

    @AfterEach
    void clean() {
        videos.deleteAll();
    }

    private void save(String youtubeId) {
        Video v = new Video(youtubeId, "제목 " + youtubeId);
        v.setChannel("테스트 채널");
        v.setDuration(40);
        videos.saveAndFlush(v);
    }

    @Test
    void stopsAtTheDailyLimitAndDoesNotCallGeminiAnyMore() {
        for (int i = 1; i <= 6; i++) {
            save("daily00000" + i);
            client.will("daily00000" + i, TagResponses.validJson());
        }

        BatchResult first = service.runBatch();

        assertThat(first.tagged()).as("배치 상한 10 이어도 하루 상한 4 가 먼저").isEqualTo(4);
        assertThat(client.calls).hasSize(4);

        BatchResult second = service.runBatch();

        assertThat(second.tagged()).isZero();
        assertThat(client.calls).as("상한에 닿은 뒤에는 호출하지 않는다").hasSize(4);
        assertThat(videos.findTaggingTargetIds(10, 5)).hasSize(2);
    }

    @Test
    void failuresCountTowardTheDailyLimitPerVideo() {
        for (int i = 1; i <= 6; i++) {
            save("fail00000" + i + "x");
            client.will("fail00000" + i + "x", new TagCallException(Kind.RETRYABLE, "Gemini HTTP 503"));
        }
        // 일시 오류 5번 재시도 분량
        client.script.replaceAll((k, q) -> {
            for (int i = 0; i < 4; i++) q.add(new TagCallException(Kind.RETRYABLE, "Gemini HTTP 503"));
            return q;
        });

        service.runBatch();
        int calls = client.calls.size();
        service.runBatch();

        assertThat(client.calls).as("첫 배치에서 영상 4개가 실패로 집계되어 두 번째는 호출 없음").hasSize(calls);
    }

    @Test
    void consecutivePermanentFailuresStopTheBatchBeforeTouchingMoreVideos() {
        // 일일 상한 4 보다 작은 3 으로 연속 영구 실패를 확인한다
        for (int i = 1; i <= 4; i++) {
            save("perm00000" + i + "xx");
            client.will("perm00000" + i + "xx", new TagCallException(Kind.PERMANENT, "Gemini HTTP 400 INVALID_ARGUMENT"));
        }

        BatchResult r = service.runBatch();

        assertThat(r.aborted()).isTrue();
        assertThat(client.calls).as("3번째 영구 실패 뒤 멈춤, 4번째는 건드리지 않음").hasSize(3);
        assertThat(videos.findByYoutubeId("perm000004xx").orElseThrow().getTagAttempts()).isZero();
        assertThat(videos.findByYoutubeId("perm000001xx").orElseThrow().isAvailable()).isTrue();
    }

    @Test
    void threeConsecutiveForbiddenStopTheBatchWithoutChangingAnyVideoState() {
        for (int i = 1; i <= 4; i++) {
            save("forb00000" + i + "xx");
            client.will("forb00000" + i + "xx", new TagCallException(Kind.FORBIDDEN, "Gemini HTTP 403 PERMISSION_DENIED"));
        }

        BatchResult r = service.runBatch();

        assertThat(r.aborted()).isTrue();
        assertThat(client.calls).as("3번째 403 뒤 멈춤, 4번째는 건드리지 않음").hasSize(3);
        for (int i = 1; i <= 4; i++) {
            var v = videos.findByYoutubeId("forb00000" + i + "xx").orElseThrow();
            assertThat(v.getTagAttempts()).isZero();
            assertThat(v.isAvailable()).isTrue();
            assertThat(v.getTagFailedAt()).isNull();
        }
    }
}
