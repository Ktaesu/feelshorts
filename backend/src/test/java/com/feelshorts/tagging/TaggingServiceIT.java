package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.TestcontainersConfiguration;
import com.feelshorts.tagging.TagCallException.Kind;
import com.feelshorts.tagging.TaggingService.BatchResult;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 태깅 배치 통합 테스트: 실제 PostgreSQL(Testcontainers)과 가짜 Gemini 호출부. 실제 YouTube/Gemini API 는 호출하지 않는다.
 * 재시도 대기는 기록만 하고 실제로 기다리지 않는다.
 */
@Import({TestcontainersConfiguration.class, TaggingServiceIT.FakeGemini.class})
@SpringBootTest(properties = "feelshorts.tagging.batch-size=2")
class TaggingServiceIT {

    /** youtubeId 별로 미리 정해 둔 응답(String) 또는 호출 오류(TagCallException)를 차례로 돌려준다. */
    static class ScriptedClient implements VideoTagClient {
        final Map<String, Deque<Object>> script = new HashMap<>();
        final List<String> calls = new ArrayList<>();

        void will(String youtubeId, Object... outcomes) {
            script.computeIfAbsent(youtubeId, k -> new ArrayDeque<>()).addAll(List.of(outcomes));
        }

        void reset() {
            script.clear();
            calls.clear();
        }

        @Override
        public String requestTags(TagRequest request) {
            calls.add(request.youtubeId());
            Deque<Object> q = script.get(request.youtubeId());
            if (q == null || q.isEmpty()) {
                throw new AssertionError("예상하지 못한 Gemini 호출: " + request.youtubeId());
            }
            Object next = q.poll();
            if (next instanceof TagCallException e) throw e;
            return (String) next;
        }

        long callsFor(String id) {
            return calls.stream().filter(id::equals).count();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeGemini {
        @Bean @Primary ScriptedClient scriptedClient() { return new ScriptedClient(); }
        @Bean @Primary TagResponses.RecordingSleeper recordingSleeper() { return new TagResponses.RecordingSleeper(); }
    }

    @Autowired TaggingService service;
    @Autowired VideoRepository videos;
    @Autowired ScriptedClient client;
    @Autowired TagResponses.RecordingSleeper sleeper;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;

    @BeforeEach
    void setUp() {
        videos.deleteAll();
        client.reset();
        sleeper.slept.clear();
    }

    @AfterEach
    void clean() {
        videos.deleteAll();
    }

    private Video save(String youtubeId, String title) {
        Video v = new Video(youtubeId, title);
        v.setChannel("테스트 채널");
        v.setDuration(40);
        return videos.saveAndFlush(v);
    }

    private Video reload(String youtubeId) {
        return videos.findByYoutubeId(youtubeId).orElseThrow();
    }

    private static TagCallException unavailable() {
        return new TagCallException(Kind.RETRYABLE, "Gemini HTTP 503 UNAVAILABLE");
    }

    @Test
    void migrationV2IsApplied() {
        assertThat(jdbc.queryForObject("SELECT success FROM flyway_schema_history WHERE version = '2'", Boolean.class))
                .isTrue();
    }

    @Test
    void schedulerBeanIsNotCreatedByDefault() {
        assertThat(context.getBeanNamesForType(TaggingBatch.class)).isEmpty();
        assertThat(context.getBean(TaggingProperties.class).enabled()).isFalse();
        assertThat(context.getBean(TaggingProperties.class).autoApproveEnabled()).isFalse();
        assertThat(context.getBean(TaggingProperties.class).model()).isEqualTo("gemini-3.5-flash-lite");
    }

    @Test
    void targetsAreUntaggedAndAvailableVideosOnly() {
        save("untagged001", "대상");
        Video tagged = save("tagged00001", "이미 태깅됨");
        tagged.setTaggedAt(Instant.now());
        videos.saveAndFlush(tagged);
        Video gone = save("gone0000001", "내려간 영상");
        gone.setAvailable(false);
        videos.saveAndFlush(gone);

        List<Long> ids = videos.findTaggingTargetIds(10, 5);

        assertThat(ids).containsExactly(reload("untagged001").getId());
    }

    @Test
    void queueOrdersNeverFailedFirstThenOldestFailure() {
        Video failedLongAgo = save("failed00001", "오래전 실패");
        Video neverFailed = save("neverfail01", "실패한 적 없음");
        Video failedRecently = save("failed00002", "최근 실패");
        failedLongAgo.setTagFailedAt(Instant.parse("2026-12-01T00:00:00Z"));
        failedRecently.setTagFailedAt(Instant.parse("2026-12-05T00:00:00Z"));
        videos.saveAndFlush(failedLongAgo);
        videos.saveAndFlush(failedRecently);

        assertThat(videos.findTaggingTargetIds(10, 5))
                .containsExactly(neverFailed.getId(), failedLongAgo.getId(), failedRecently.getId());
    }

    @Test
    void savesParsedTagsAndAppliesCodeRules() {
        save("tagok000001", "번아웃은 게으름이 아니에요");
        var m = TagResponses.valid();
        m.put("role_confidence", 0.9);
        m.put("secondary_role", "힐링");
        m.put("topics", List.of(TagResponses.topic("번아웃", 0.6), TagResponses.topic("관계", 0.4)));
        m.put("keywords", List.of("번아웃"));
        client.will("tagok000001", TagResponses.json(m));

        BatchResult result = service.runBatch();

        assertThat(result.tagged()).isEqualTo(1);
        Video v = reload("tagok000001");
        assertThat(v.getTaggedAt()).isNotNull();
        assertThat(v.getTagModel()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(v.getRole()).isEqualTo("위로");
        assertThat(v.getSecondaryRole()).isEqualTo("힐링");
        assertThat(v.getTopics()).containsExactly("번아웃"); // 관계 0.4 는 제거
        assertThat(v.getTopicConfidences()).containsOnlyKeys("번아웃").containsEntry("번아웃", 0.6);
        assertThat(v.getRoleConfidence()).isEqualByComparingTo("0.90");
        assertThat(v.getConfidence()).isEqualByComparingTo("0.60"); // min(역할 0.9, 주제 0.6)
        assertThat(v.getFormat()).isEqualTo("기타");
        assertThat(v.getKeywords()).containsExactly("번아웃");
        assertThat(v.getEvidence()).hasSize(1);
        assertThat(v.getTagReason()).isNotBlank();
        assertThat(v.getReviewStatus()).isEqualTo("pending");
        assertThat(v.isUnsafe()).isFalse();
        assertThat(v.isExcluded()).isFalse();
        assertThat(v.getTagAttempts()).isZero();
    }

    @Test
    void highConfidenceIsStillPendingBecauseAutoApproveIsOff() {
        save("pending0001", "확신도 높은 영상");
        var m = TagResponses.valid();
        m.put("role_confidence", 0.95);
        m.put("topics", List.of());
        client.will("pending0001", TagResponses.json(m));

        service.runBatch();

        assertThat(reload("pending0001").getReviewStatus()).isEqualTo("pending");
    }

    @Test
    void lowConfidenceIsDiscardedAsRejectedButStillMarkedTagged() {
        save("lowconf0001", "근거가 거의 없음");
        var m = TagResponses.valid();
        m.put("role_confidence", 0.4);
        m.put("topics", List.of());
        client.will("lowconf0001", TagResponses.json(m));

        service.runBatch();

        Video v = reload("lowconf0001");
        assertThat(v.getReviewStatus()).isEqualTo("rejected");
        assertThat(v.getTaggedAt()).isNotNull();
    }

    @Test
    void collectionTimeNeedsReviewGoesToPendingEvenWhenConfidenceIsLow() {
        Video v0 = save("longlow00001", "길이 확인 저확신");
        v0.setDuration(120);
        v0.setNeedsReview(true);
        videos.saveAndFlush(v0);
        var m = TagResponses.valid();
        m.put("role_confidence", 0.4);
        m.put("topics", List.of());
        client.will("longlow00001", TagResponses.json(m)); // 모델은 needs_review=false, 저확신도

        BatchResult result = service.runBatch();

        assertThat(result.tagged()).isEqualTo(1); // 실제로 태깅이 적용됐는지
        Video v = reload("longlow00001");
        assertThat(v.getReviewStatus()).isEqualTo("pending"); // 거절 탭으로 빠지지 않는다
        assertThat(v.isNeedsReview()).isTrue();
    }

    @Test
    void lowConfidenceWithoutCollectionFlagIsStillRejected() {
        save("shortlow0001", "짧은 저확신");
        var m = TagResponses.valid();
        m.put("role_confidence", 0.4);
        m.put("topics", List.of());
        client.will("shortlow0001", TagResponses.json(m));

        service.runBatch();

        assertThat(reload("shortlow0001").getReviewStatus()).isEqualTo("rejected");
    }

    @Test
    void collectionTimeNeedsReviewFlagSurvivesTaggingThatSaysFalse() {
        Video v0 = save("longclip0001", "길이 확인 영상");
        v0.setDuration(120);
        v0.setNeedsReview(true); // 수집 단계의 61~180초 표시
        videos.saveAndFlush(v0);
        client.will("longclip0001", TagResponses.json(TagResponses.valid())); // 모델은 needs_review=false

        service.runBatch();

        Video v = reload("longclip0001");
        assertThat(v.getTaggedAt()).isNotNull();
        assertThat(v.isNeedsReview()).isTrue();
    }

    @Test
    void unsafeAndNeedsReviewAreKeptAndGoToPending() {
        save("unsafe00001", "위험 의심");
        var m = TagResponses.valid();
        m.put("role_confidence", 0.3);
        m.put("topics", List.of());
        m.put("unsafe", true);
        m.put("unsafe_reasons", List.of(4));
        m.put("needs_review", true);
        m.put("needs_review_reasons", List.of(1, 2));
        client.will("unsafe00001", TagResponses.json(m));

        service.runBatch();

        Video v = reload("unsafe00001");
        assertThat(v.getReviewStatus()).isEqualTo("pending");
        assertThat(v.isUnsafe()).isTrue();
        assertThat(v.getUnsafeReasons()).containsExactly((short) 4);
        assertThat(v.isNeedsReview()).isTrue();
        assertThat(v.getNeedsReviewReasons()).containsExactly((short) 1, (short) 2);
    }

    @Test
    void excludedVideoIsKeptWithMarkAndKeywordsAsPending() {
        save("excluded001", "게임 영상");
        client.will("excluded001", TagResponses.json(TagResponses.excluded()));

        service.runBatch();

        Video v = reload("excluded001");
        assertThat(v.isExcluded()).isTrue();
        assertThat(v.getExcludeReason()).isEqualTo("게임 클립은 일관되게 제외");
        assertThat(v.getKeywords()).containsExactly("롤");
        assertThat(v.getRole()).isNull();
        assertThat(v.getFormat()).isEqualTo("기타");
        assertThat(v.getReviewStatus()).isEqualTo("pending");
        assertThat(v.getTaggedAt()).isNotNull();
        assertThat(videos.findById(v.getId())).isPresent(); // 삭제하지 않는다
    }

    @Test
    void keywordRuleMarksExcludeCandidateEvenWhenModelDidNotExclude() {
        save("candidate01", "롤 하이라이트 웃긴 장면");
        var m = TagResponses.valid();
        m.put("role", "웃음");
        m.put("role_confidence", 0.95);
        m.put("topics", List.of());
        client.will("candidate01", TagResponses.json(m));

        service.runBatch();

        Video v = reload("candidate01");
        assertThat(v.isExcludeCandidate()).isTrue();
        assertThat(v.isExcluded()).isFalse(); // 최종 제외는 사람이 검수에서 확정
        assertThat(v.getReviewStatus()).isEqualTo("pending");
    }

    @Test
    void musicStudyAndPromotionalVideosGoToPending() {
        save("music000001", "노래");
        save("promo000001", "광고");
        var music = TagResponses.valid();
        music.put("role", "힐링");
        music.put("role_confidence", 0.95);
        music.put("topics", List.of());
        music.put("format", "음악");
        client.will("music000001", TagResponses.json(music));
        var promo = TagResponses.valid();
        promo.put("role_confidence", 0.95);
        promo.put("topics", List.of());
        promo.put("is_promotional", true);
        client.will("promo000001", TagResponses.json(promo));

        service.runBatch();

        assertThat(reload("music000001").getReviewStatus()).isEqualTo("pending");
        assertThat(reload("promo000001").getReviewStatus()).isEqualTo("pending");
        assertThat(reload("promo000001").isPromotional()).isTrue();
    }

    @Test
    void failedCallIsRetriedFiveTimesThenLeftInQueueForNextBatch() {
        save("queue000001", "계속 실패");
        client.will("queue000001", unavailable(), unavailable(), unavailable(), unavailable(), unavailable());

        BatchResult first = service.runBatch();

        assertThat(first.queued()).isEqualTo(1);
        assertThat(client.callsFor("queue000001")).isEqualTo(5);
        assertThat(sleeper.slept).containsExactly(
                Duration.ofSeconds(5), Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60));
        Video v = reload("queue000001");
        assertThat(v.getTaggedAt()).as("태깅되지 않은 채로 큐에 남음").isNull();
        assertThat(v.getTagAttempts()).as("일시 오류는 시도 횟수에 세지 않는다").isEqualTo(0);
        assertThat(v.getTagFailedAt()).isNotNull();
        assertThat(v.getTagLastError()).contains("5회 시도 후 실패").contains("503");
        assertThat(v.getReviewStatus()).isEqualTo("pending");
        assertThat(v.getRole()).isNull();

        // 다음 배치에서 다시 시도해 성공하면 큐에서 빠진다
        sleeper.slept.clear();
        client.will("queue000001", TagResponses.validJson());
        BatchResult second = service.runBatch();

        assertThat(second.tagged()).isEqualTo(1);
        Video after = reload("queue000001");
        assertThat(after.getTaggedAt()).isNotNull();
        assertThat(after.getTagLastError()).isNull();
        assertThat(after.getTagAttempts()).isEqualTo(0);
        assertThat(videos.findTaggingTargetIds(10, 5)).isEmpty();
    }

    @Test
    void longOutageNeverRemovesHealthyVideosFromQueue() {
        save("outage00001", "장애 중");
        for (int i = 0; i < 8; i++) {
            client.will("outage00001", unavailable(), unavailable(), unavailable(), unavailable(), unavailable());
            service.runBatch();
        }
        Video v = reload("outage00001");
        assertThat(v.getTagAttempts()).isZero();
        assertThat(v.isAvailable()).isTrue();
        assertThat(videos.findTaggingTargetIds(10, 5)).containsExactly(v.getId());
    }

    @Test
    void permanentFailureReachingTheCapRemovesVideoFromQueueAndMarksItUnavailable() {
        save("gone0000001", "삭제된 영상");
        for (int i = 1; i <= 4; i++) {
            client.will("gone0000001", new TagCallException(Kind.PERMANENT, "Gemini HTTP 400 INVALID_ARGUMENT"));
            BatchResult r = service.runBatch();
            assertThat(r.queued()).as("%d번째", i).isEqualTo(1);
            assertThat(reload("gone0000001").isAvailable()).as("%d번째는 아직 볼 수 있음", i).isTrue();
            assertThat(reload("gone0000001").getTagAttempts()).isEqualTo(i);
        }

        client.will("gone0000001", new TagCallException(Kind.PERMANENT, "Gemini HTTP 400 INVALID_ARGUMENT"));
        BatchResult fifth = service.runBatch();

        assertThat(fifth.unavailable()).isEqualTo(1);
        Video v = reload("gone0000001");
        assertThat(v.getTagAttempts()).isEqualTo(5);
        assertThat(v.isAvailable()).isFalse();
        assertThat(v.getTaggedAt()).isNull();
        assertThat(v.getTagLastError()).contains("400");
        assertThat(videos.findTaggingTargetIds(10, 5)).isEmpty();

        // 큐에서 빠졌으므로 다음 배치는 호출하지 않는다
        int callsBefore = client.calls.size();
        service.runBatch();
        assertThat(client.calls).hasSize(callsBefore);
    }

    @Test
    void queueQueryAlsoSkipsVideosAtTheAttemptCap() {
        Video capped = save("capped00001", "상한 도달");
        capped.setTagAttempts(5);
        videos.saveAndFlush(capped);
        Video below = save("below000001", "상한 미만");
        below.setTagAttempts(4);
        videos.saveAndFlush(below);

        assertThat(videos.findTaggingTargetIds(10, 5)).containsExactly(below.getId());
    }

    @Test
    void permanentCallErrorGoesToQueueWithoutRetrying() {
        save("perm0000001", "내려간 영상");
        client.will("perm0000001", new TagCallException(Kind.PERMANENT, "Gemini HTTP 400 INVALID_ARGUMENT"));

        BatchResult r = service.runBatch();

        assertThat(r.queued()).isEqualTo(1);
        assertThat(client.callsFor("perm0000001")).isEqualTo(1);
        assertThat(sleeper.slept).isEmpty();
        assertThat(reload("perm0000001").getTagAttempts()).isEqualTo(1);
    }

    @Test
    void fatalErrorStopsTheBatchWithoutMarkingVideosFailed() {
        save("fatal000001", "첫 영상");
        save("fatal000002", "둘째 영상");
        client.will("fatal000001", new TagCallException(Kind.FATAL, "GEMINI_API_KEY 가 설정되지 않음"));

        BatchResult r = service.runBatch();

        assertThat(r.aborted()).isTrue();
        assertThat(client.calls).hasSize(1); // 두 번째 영상은 호출하지 않음
        assertThat(reload("fatal000001").getTagAttempts()).isZero();
        assertThat(reload("fatal000001").getTagFailedAt()).isNull();
    }

    @Test
    void forbiddenWithoutKeyClueKeepsVideoStateAndIsRetriedNextBatch() {
        save("forb0000001", "막힌 영상");
        save("forb0000002", "정상 영상");
        client.will("forb0000001", new TagCallException(Kind.FORBIDDEN, "Gemini HTTP 403 PERMISSION_DENIED"));
        client.will("forb0000002", TagResponses.validJson());

        BatchResult r = service.runBatch();

        assertThat(r.aborted()).isFalse();
        assertThat(reload("forb0000002").getTaggedAt()).isNotNull(); // 뒤 영상은 막히지 않는다
        Video blocked = reload("forb0000001");
        assertThat(blocked.getTagAttempts()).isZero();
        assertThat(blocked.isAvailable()).isTrue();
        assertThat(blocked.getTagFailedAt()).isNull();
        assertThat(blocked.getTaggedAt()).isNull();
        assertThat(videos.findTaggingTargetIds(10, 5)).contains(blocked.getId()); // 다음 배치 대상
    }

    @Test
    void invalidResponseIsDiscardedAndRetriedOnce() {
        save("invalid0001", "첫 응답이 규칙 위반");
        var bad = TagResponses.valid();
        bad.put("secondary_role", "가족");
        client.will("invalid0001", TagResponses.json(bad), TagResponses.validJson());

        BatchResult r = service.runBatch();

        assertThat(r.tagged()).isEqualTo(1);
        assertThat(client.callsFor("invalid0001")).isEqualTo(2);
        Video v = reload("invalid0001");
        assertThat(v.getRole()).isEqualTo("위로");
        assertThat(v.getSecondaryRole()).isNull();
        assertThat(v.getTaggedAt()).isNotNull();
    }

    @Test
    void invalidTwiceIsSavedAsPendingWithoutTagsAndNotRetaggedLater() {
        save("invalid0002", "계속 규칙 위반");
        var bad = TagResponses.valid();
        bad.put("format", "사연");
        client.will("invalid0002", TagResponses.json(bad), TagResponses.json(bad));

        BatchResult r = service.runBatch();

        assertThat(r.invalidPending()).isEqualTo(1);
        assertThat(client.callsFor("invalid0002")).isEqualTo(2); // 재시도는 1회
        Video v = reload("invalid0002");
        assertThat(v.getReviewStatus()).isEqualTo("pending");
        assertThat(v.getRole()).isNull();
        assertThat(v.getFormat()).isNull();
        assertThat(v.getTaggedAt()).isNotNull();
        assertThat(v.getTagReason()).startsWith("[검증 실패]").contains("format");

        service.runBatch();
        assertThat(client.callsFor("invalid0002")).as("영상마다 한 번만 태깅").isEqualTo(2);
    }

    @Test
    void garbageTextResponseIsTreatedLikeInvalid() {
        save("garbage0001", "JSON 이 아닌 응답");
        client.will("garbage0001", "죄송합니다.", "");

        BatchResult r = service.runBatch();

        assertThat(r.invalidPending()).isEqualTo(1);
        assertThat(reload("garbage0001").getReviewStatus()).isEqualTo("pending");
    }

    @Test
    void eachVideoIsTaggedOnlyOnce() {
        save("once0000001", "한 번만");
        client.will("once0000001", TagResponses.validJson());

        service.runBatch();
        service.runBatch();
        service.runBatch();

        assertThat(client.callsFor("once0000001")).isEqualTo(1);
    }

    @Test
    void batchSizeLimitsHowManyVideosAreProcessedPerRun() {
        save("limit000001", "하나");
        save("limit000002", "둘");
        save("limit000003", "셋");
        client.will("limit000001", TagResponses.validJson());
        client.will("limit000002", TagResponses.validJson());
        client.will("limit000003", TagResponses.validJson());

        BatchResult r = service.runBatch();

        assertThat(r.tagged()).isEqualTo(2); // feelshorts.tagging.batch-size=2
        assertThat(reload("limit000003").getTaggedAt()).isNull();

        assertThat(service.runBatch().tagged()).isEqualTo(1); // 남은 것은 다음 배치가 처리
        assertThat(reload("limit000003").getTaggedAt()).isNotNull();
    }

    @Test
    void unavailableVideoIsNeverSentToGemini() {
        Video gone = save("gone0000002", "내려간 영상");
        gone.setAvailable(false);
        videos.saveAndFlush(gone);

        BatchResult r = service.runBatch();

        assertThat(r.tagged() + r.queued() + r.invalidPending()).isZero();
        assertThat(client.calls).isEmpty();
    }

    @Test
    void oneFailingVideoDoesNotBlockTheOthers() {
        save("mixed000001", "실패");
        save("mixed000002", "성공");
        client.will("mixed000001", new TagCallException(Kind.PERMANENT, "400"));
        client.will("mixed000002", TagResponses.validJson());

        BatchResult r = service.runBatch();

        assertThat(r.queued()).isEqualTo(1);
        assertThat(r.tagged()).isEqualTo(1);
        assertThat(reload("mixed000002").getTaggedAt()).isNotNull();
    }
}
