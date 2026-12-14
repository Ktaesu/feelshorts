package com.feelshorts.collect;

import com.feelshorts.common.TestKeywords;
import com.feelshorts.common.TestKeywords;
import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.collect.Fakes.FakeApi;
import com.feelshorts.collect.Fakes.FakeLedger;
import com.feelshorts.collect.Fakes.FakeSearchLog;
import com.feelshorts.collect.Fakes.FakeStore;
import com.feelshorts.video.Video;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 실제 YouTube 호출과 DB 없이 필터·중복·쿼터 로직을 검증한다 (응답은 가짜 YouTubeApi 가 돌려준다). */
class CollectionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");

    private final FakeApi api = new FakeApi();
    private final FakeStore store = new FakeStore();
    private final FakeSearchLog searchLog = new FakeSearchLog();
    private FakeLedger ledger = new FakeLedger(8000);

    private CollectionService service(List<String> queries, int maxSearchCalls, int maxPerChannel) {
        CollectProperties props = TestProps.with(queries, maxSearchCalls, ledger.budget, maxPerChannel);
        api.ledger = ledger;
        return new CollectionService(props, api, ledger, searchLog, store, new CandidateFilter(props),
                TestKeywords.matcher(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static YouTubeVideo.Builder good(String id) {
        return YouTubeVideo.builder(id).title("감동 영상 " + id).channelId("UC-" + id).channelTitle("채널-" + id);
    }

    @Test
    void savedVideoIsUntaggedAndReadyForTaggingBatch() {
        api.search("반려견 감동", "aaaaaaaaaa1").video(good("aaaaaaaaaa1").durationSeconds(42).build());

        CollectionReport report = service(List.of("반려견 감동"), 5, 2).run();

        assertThat(report.saved).isEqualTo(1);
        Video v = store.saved.get("aaaaaaaaaa1");
        assertThat(v.getTitle()).isEqualTo("감동 영상 aaaaaaaaaa1");
        assertThat(v.getChannel()).isEqualTo("채널-aaaaaaaaaa1");
        assertThat(v.getDuration()).isEqualTo(42);
        assertThat(v.getTaggedAt()).isNull();               // 태깅 배치 대상
        assertThat(v.getLastCheckedAt()).isEqualTo(NOW);
        assertThat(v.isAvailable()).isTrue();
        assertThat(v.getReviewStatus()).isEqualTo("pending");
        assertThat(v.isExcludeCandidate()).isFalse();
        assertThat(v.isNeedsReview()).isFalse();
        assertThat(report.stoppedReason).isNull();
    }

    @Test
    void machineFiltersRejectEachBadVideoAndKeepTheGoodOne() {
        api.search("q", "good0000001", "noembed0001", "kids0000001", "long0000001", "english0001", "private0001");
        api.video(good("good0000001").build())
                .video(good("noembed0001").embeddable(false).build())
                .video(good("kids0000001").madeForKids(true).build())
                .video(good("long0000001").durationSeconds(300).build())
                .video(good("english0001").defaultAudioLanguage("en").build())
                .video(good("private0001").privacyStatus("private").build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(store.saved.keySet()).containsExactly("good0000001");
        assertThat(report.rejected).containsEntry("NOT_EMBEDDABLE", 1).containsEntry("MADE_FOR_KIDS", 1)
                .containsEntry("TOO_LONG", 1).containsEntry("NOT_KOREAN", 1).containsEntry("NOT_PUBLIC", 1);
        assertThat(report.saved).isEqualTo(1);
    }

    @Test
    void landscapeVideoIsNotSavedAndIsCountedAsNotVertical() {
        api.search("q", "vertical0001", "landscape001");
        api.video(good("vertical0001").embedSize(405, 720).build())
                .video(good("landscape001").durationSeconds(45).embedSize(720, 405).build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(store.saved.keySet()).containsExactly("vertical0001");
        assertThat(report.rejected).containsEntry("NOT_VERTICAL", 1);
    }

    @Test
    void videosAlreadyInDbAreSkippedBeforeSpendingAFetch() {
        store.existing("dupindb0001", "다른 채널");
        api.search("q", "dupindb0001", "new00000001")
                .video(good("dupindb0001").build()).video(good("new00000001").build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(report.duplicatesInDb).isEqualTo(1);
        assertThat(api.fetchCalls).containsExactly(List.of("new00000001")); // 중복 id 는 videos.list 에도 안 보낸다
        assertThat(store.saved).containsKeys("dupindb0001", "new00000001");
        assertThat(store.saved.get("dupindb0001").getTitle()).isEqualTo("기존"); // 덮어쓰지 않는다
    }

    @Test
    void sameVideoFromTwoQueriesIsSavedOnce() {
        api.search("q1", "shared00001", "only1000001").search("q2", "shared00001", "only2000001")
                .video(good("shared00001").build()).video(good("only1000001").build()).video(good("only2000001").build());

        CollectionReport report = service(List.of("q1", "q2"), 5, 2).run();

        assertThat(report.duplicatesInRun).isEqualTo(1);
        assertThat(report.saved).isEqualTo(3);
        assertThat(store.saveAttempts).isEqualTo(3);
    }

    @Test
    void raceWithAnotherRunIsCountedAsDuplicateNotAnError() {
        api.search("q", "race0000001").video(good("race0000001").build());
        FakeStore racing = new FakeStore() {
            @Override
            public boolean saveNew(Video video) {
                return false; // 조회 뒤 저장 전에 다른 실행이 먼저 넣은 상황
            }
        };
        CollectProperties props = TestProps.with(List.of("q"), 5, 8000, 2);
        api.ledger = ledger;
        CollectionReport report = new CollectionService(props, api, ledger, searchLog, racing,
                new CandidateFilter(props), TestKeywords.matcher(), Clock.fixed(NOW, ZoneOffset.UTC)).run();

        assertThat(report.saved).isZero();
        assertThat(report.duplicatesInDb).isEqualTo(1);
    }

    @Test
    void excludeCandidateIsFlaggedButStoredNotDeleted() {
        api.search("q", "game0000001", "fan00000001", "pol00000001", "plain000001")
                .video(good("game0000001").title("페이커 롤 명장면").build())
                .video(good("fan00000001").channelTitle("아이돌 공식").description("직캠 모음").build())
                .video(good("pol00000001").description("대통령 연설").build())
                .video(good("plain000001").build());

        CollectionReport report = service(List.of("q"), 5, 5).run();

        assertThat(report.saved).isEqualTo(4);
        assertThat(report.excludeCandidates).isEqualTo(3);
        assertThat(store.saved.get("game0000001").isExcludeCandidate()).isTrue();
        assertThat(store.saved.get("fan00000001").isExcludeCandidate()).isTrue();
        assertThat(store.saved.get("pol00000001").isExcludeCandidate()).isTrue();
        assertThat(store.saved.get("plain000001").isExcludeCandidate()).isFalse();
        assertThat(store.saved.get("game0000001").getReviewStatus()).isEqualTo("pending"); // 폐기하지 않고 검수 대기
    }

    @Test
    void videosOver60SecondsAreSavedWithHumanCheckFlag() {
        api.search("q", "len60000001", "len61000001")
                .video(good("len60000001").durationSeconds(60).build())
                .video(good("len61000001").durationSeconds(61).build());

        CollectionReport report = service(List.of("q"), 5, 5).run();

        assertThat(store.saved.get("len60000001").isNeedsReview()).isFalse();
        assertThat(store.saved.get("len61000001").isNeedsReview()).isTrue();
        assertThat(report.needsHumanCheck).isEqualTo(1);
    }

    @Test
    void channelLimitCountsExistingAndNewVideos() {
        store.existing("old00000001", "같은채널");
        api.search("q", "same0000001", "same0000002", "same0000003")
                .video(good("same0000001").channelId("UCsame").channelTitle("같은채널").build())
                .video(good("same0000002").channelId("UCsame").channelTitle("같은채널").build())
                .video(good("same0000003").channelId("UCsame").channelTitle("같은채널").build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        // 기존 1개 + 새 1개 = 2개(상한). 나머지는 채널 상한으로 탈락
        assertThat(store.saved).containsKeys("old00000001", "same0000001").doesNotContainKeys("same0000002", "same0000003");
        assertThat(report.rejected).containsEntry("CHANNEL_LIMIT", 2);
    }

    @Test
    void channelLimitUsesChannelIdNotName() {
        // 이름이 같아도 channelId 가 다르면 다른 채널이다. 같은 id 는 이름이 달라도 한 채널이다.
        store.existing("old00000001", "UCaaa", "같은이름");
        store.existing("old00000002", "UCaaa", "같은이름");
        api.search("q", "othr0000001", "same0000001", "same0000002")
                .video(good("othr0000001").channelId("UCbbb").channelTitle("같은이름").build())
                .video(good("same0000001").channelId("UCaaa").channelTitle("바뀐이름").build())
                .video(good("same0000002").channelId("UCbbb").channelTitle("같은이름").build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(store.saved).containsKeys("othr0000001", "same0000002").doesNotContainKey("same0000001");
        assertThat(store.saved.get("othr0000001").getChannelId()).isEqualTo("UCbbb");
        assertThat(report.rejected).containsEntry("CHANNEL_LIMIT", 1);
    }

    @Test
    void channelLimitStaysCorrectWhenAnIdLessVideoIsSavedBetweenIdVideos() {
        // (UCaaa, 이름) -> (id 없음, 이름) -> (UCaaa, 이름): 둘째 저장이 UCaaa 집계에도 들어가므로 셋째는 상한(2)에 걸린다
        api.search("q", "same0000001", "same0000002", "same0000003")
                .video(good("same0000001").channelId("UCaaa").channelTitle("이름").build())
                .video(good("same0000002").channelId(null).channelTitle("이름").build())
                .video(good("same0000003").channelId("UCaaa").channelTitle("이름").build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(store.saved).containsKeys("same0000001", "same0000002").doesNotContainKey("same0000003");
        assertThat(report.rejected).containsEntry("CHANNEL_LIMIT", 1);
    }

    @Test
    void channelLimitCombinesIdAndLegacyNameRowsForTheSameCandidate() {
        // id 없는 기존 행 2개(이름 옛이름) + 같은 실행에서 UCaaa/새이름 저장 -> UCaaa/옛이름 후보는 3개로 보고 거부
        store.existing("old00000001", "옛이름");
        store.existing("old00000002", "옛이름");
        api.search("q", "same0000001", "same0000002")
                .video(good("same0000001").channelId("UCaaa").channelTitle("새이름").build())
                .video(good("same0000002").channelId("UCaaa").channelTitle("옛이름").build());

        CollectionReport report = service(List.of("q"), 5, 3).run();

        assertThat(store.saved).containsKey("same0000001").doesNotContainKey("same0000002");
        assertThat(report.rejected).containsEntry("CHANNEL_LIMIT", 1);
    }

    @Test
    void channelLimitFallsBackToNameWhenCandidateHasNoIdEvenIfExistingRowsHaveIds() {
        store.existing("old00000001", "UCaaa", "채널");
        store.existing("old00000002", "UCaaa", "채널");
        api.search("q", "same0000001")
                .video(good("same0000001").channelId(null).channelTitle("채널").build());

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(store.saved).doesNotContainKey("same0000001");
        assertThat(report.rejected).containsEntry("CHANNEL_LIMIT", 1);
    }

    @Test
    void fetchesInChunksOfAtMost50() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            String id = String.format("vid%08d", i);
            ids.add(id);
            api.video(good(id).build());
        }
        api.search("q", ids.toArray(String[]::new));

        CollectionReport report = service(List.of("q"), 5, 1).run();

        assertThat(api.fetchCalls).extracting(List::size).containsExactly(50, 50, 20);
        assertThat(report.candidates).isEqualTo(120);
    }

    @Test
    void missingVideosFromListResponseAreCounted() {
        api.search("q", "gone0000001", "here0000001").video(good("here0000001").build()); // gone 은 응답에 없음

        CollectionReport report = service(List.of("q"), 5, 2).run();

        assertThat(report.missing).isEqualTo(1);
        assertThat(report.saved).isEqualTo(1);
    }

    // ---- 쿼터와 호출 상한 ----

    @Test
    void searchCallsAreCappedByRunLimit() {
        api.search("q1", "a0000000001").search("q2", "a0000000002").search("q3", "a0000000003");

        CollectionReport report = service(List.of("q1", "q2", "q3"), 2, 2).run();

        assertThat(api.searchCalls).containsExactly("q1", "q2");
        assertThat(report.searchCalls).isEqualTo(2);
        assertThat(ledger.used).isEqualTo(202); // 검색 2회(200) + videos.list 2회(2)
    }

    @Test
    void stopsBeforeCallingWhenDailyBudgetCannotCoverASearch() {
        ledger = new FakeLedger(250); // 검색 2번(200) 뒤 남은 50 < 100
        api.search("q1", "a0000000001").search("q2", "a0000000002").search("q3", "a0000000003");
        api.video(good("a0000000001").build());

        CollectionReport report = service(List.of("q1", "q2", "q3"), 10, 2).run();

        assertThat(api.searchCalls).containsExactly("q1", "q2");   // q3 는 호출조차 하지 않는다
        assertThat(report.stoppedReason).contains("쿼터");
        assertThat(report.saved).isEqualTo(1);                      // 앞에서 저장한 영상은 남는다
    }

    @Test
    void quotaExhaustedFromApiStopsRunAndKeepsEarlierSaves() {
        api.search("q1", "a0000000001").search("q3", "a0000000003").video(good("a0000000001").build());
        api.searchFailures.put("q2", new QuotaExhaustedException("YouTube 가 쿼터 소진을 알렸다"));

        CollectionReport report = service(List.of("q1", "q2", "q3"), 10, 2).run();

        assertThat(api.searchCalls).containsExactly("q1", "q2"); // q2 에서 멈춘다
        assertThat(report.stoppedReason).contains("쿼터");
        assertThat(store.saved).containsKey("a0000000001");
    }

    @Test
    void recentlyUsedSearchIsSkippedByCooldown() {
        searchLog.lastUsed.put("SEARCH:q1", Instant.now().minusSeconds(3600)); // 1시간 전에 씀
        api.search("q2", "a0000000002").video(good("a0000000002").build());

        CollectionReport report = service(List.of("q1", "q2"), 5, 2).run();

        assertThat(api.searchCalls).containsExactly("q2");
        assertThat(report.skippedByCooldown).isEqualTo(1);
    }

    @Test
    void searchIsLoggedSoItIsNotRepeated() {
        api.search("q1", "a0000000001").video(good("a0000000001").build());

        service(List.of("q1"), 5, 2).run();

        assertThat(searchLog.records).containsExactly("SEARCH:q1:100:1:1");
    }

    @Test
    void oneFailedSourceDoesNotStopTheRun_butRepeatedFailuresDo() {
        api.searchFailures.put("bad1", new YouTubeApiException("HTTP 503", 503));
        api.searchFailures.put("bad2", new YouTubeApiException("HTTP 503", 503));
        api.search("q-ok", "a0000000001").video(good("a0000000001").build());

        CollectionReport report = service(List.of("bad1", "q-ok", "bad2"), 10, 2).run();
        assertThat(report.failedSources).isEqualTo(2);       // 사이에 성공이 있어 연속 실패가 아니다
        assertThat(report.stoppedReason).isNull();
        assertThat(report.saved).isEqualTo(1);
    }

    @Test
    void threeConsecutiveFailuresAbortTheRun() {
        for (String q : List.of("b1", "b2", "b3", "b4")) {
            api.searchFailures.put(q, new YouTubeApiException("HTTP 503", 503));
        }

        CollectionReport report = service(List.of("b1", "b2", "b3", "b4"), 10, 2).run();

        assertThat(api.searchCalls).containsExactly("b1", "b2", "b3");
        assertThat(report.stoppedReason).contains("연속");
    }

    @Test
    void failedSearchCountsTowardRunCallLimit() {
        api.searchFailures.put("bad", new YouTubeApiException("HTTP 400", 400));
        api.search("q2", "a0000000002").video(good("a0000000002").build());

        CollectionReport report = service(List.of("bad", "q2"), 1, 2).run();

        assertThat(api.searchCalls).containsExactly("bad"); // 상한 1회를 실패한 호출이 썼다
        assertThat(report.searchCalls).isEqualTo(1);
        assertThat(report.failedSources).isEqualTo(1);
    }

    @Test
    void failureAfterSuccessfulSearchStillCountsAsConsecutiveFailure() {
        // 검색은 되지만 videos.list 가 계속 실패하는 경우
        FakeApi flaky = new FakeApi() {
            @Override
            public List<YouTubeVideo> fetchVideos(List<String> ids) {
                throw new YouTubeApiException("HTTP 503", 503);
            }
        };
        flaky.search("s1", "a0000000001").search("s2", "a0000000002")
                .search("s3", "a0000000003").search("s4", "a0000000004");
        flaky.ledger = ledger;
        CollectProperties props = TestProps.with(List.of("s1", "s2", "s3", "s4"), 10, 8000, 2);

        CollectionReport report = new CollectionService(props, flaky, ledger, searchLog, store,
                new CandidateFilter(props), TestKeywords.matcher(), Clock.fixed(NOW, ZoneOffset.UTC)).run();

        assertThat(flaky.searchCalls).containsExactly("s1", "s2", "s3");
        assertThat(report.stoppedReason).contains("연속");
    }

    @Test
    void runningFlagIsReleasedEvenWhenQuotaLookupFails() {
        int[] calls = {0};
        FakeLedger broken = new FakeLedger(8000) {
            @Override
            public int usedToday() {
                if (++calls[0] == 1) throw new IllegalStateException("DB 연결 끊김");
                return super.usedToday();
            }
        };
        CollectProperties props = TestProps.with(List.of(), 5, 8000, 2);
        CollectionService svc = new CollectionService(props, api, broken, searchLog, store,
                new CandidateFilter(props), TestKeywords.matcher(), Clock.fixed(NOW, ZoneOffset.UTC));

        org.assertj.core.api.Assertions.assertThatThrownBy(svc::run).isInstanceOf(IllegalStateException.class);
        assertThat(svc.run().stoppedReason).isNull(); // "이미 실행 중" 이 아니어야 한다
    }

    @Test
    void idsWhoseDetailFetchFailedCanBeRetriedFromALaterSearch() {
        int[] fetches = {0};
        FakeApi flaky = new FakeApi() {
            @Override
            public List<YouTubeVideo> fetchVideos(List<String> ids) {
                if (++fetches[0] == 1) throw new YouTubeApiException("HTTP 503", 503);
                return super.fetchVideos(ids);
            }
        };
        flaky.search("q1", "a0000000001").search("q2", "a0000000001", "a0000000002")
                .video(good("a0000000001").build()).video(good("a0000000002").build());
        flaky.ledger = ledger;
        CollectProperties props = TestProps.with(List.of("q1", "q2"), 10, 8000, 5);

        CollectionReport report = new CollectionService(props, flaky, ledger, searchLog, store,
                new CandidateFilter(props), TestKeywords.matcher(), Clock.fixed(NOW, ZoneOffset.UTC)).run();

        assertThat(report.failedSources).isEqualTo(1);
        assertThat(report.candidates).isEqualTo(2); // A 를 두 번 만나도 고유 후보는 2개
        assertThat(store.saved.keySet()).containsExactlyInAnyOrder("a0000000001", "a0000000002");
    }

    @Test
    void secondRunWhileRunningIsRejected() {
        List<CollectionReport> inner = new ArrayList<>();
        FakeApi reentrant = new FakeApi() {
            @Override
            public List<String> searchVideoIds(String query) {
                inner.add(holder[0].run());
                return List.of();
            }
        };
        CollectProperties props = TestProps.with(List.of("q"), 5, 8000, 2);
        holder[0] = new CollectionService(props, reentrant, ledger, searchLog, store, new CandidateFilter(props),
                TestKeywords.matcher(), Clock.fixed(NOW, ZoneOffset.UTC));

        holder[0].run();

        assertThat(inner).hasSize(1);
        assertThat(inner.get(0).stoppedReason).contains("이미 실행 중");
    }

    private final CollectionService[] holder = new CollectionService[1];
}
