package com.feelshorts.collect;

import com.feelshorts.common.TestKeywords;
import com.feelshorts.common.TestKeywords;
import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.TestcontainersConfiguration;
import com.feelshorts.collect.Fakes.FakeApi;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 실제 PostgreSQL(Testcontainers)에서 쿼터 장부·검색 이력·저장소와 전체 흐름을 확인한다. YouTube 는 가짜. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CollectionDbTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired VideoRepository videos;

    @AfterEach
    void clean() {
        videos.deleteAll();
        jdbc.update("DELETE FROM collect_quota_usage");
        jdbc.update("DELETE FROM collect_search_log");
    }

    private static Clock at(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    private JdbcQuotaLedger ledger(int budget, Clock clock) {
        CollectProperties props = TestProps.with(List.of(), 20, budget, 2);
        return new JdbcQuotaLedger(jdbc, props, clock);
    }

    @Test
    void ledgerNeverExceedsBudget() {
        JdbcQuotaLedger ledger = ledger(250, at("2026-12-09T12:00:00Z"));

        assertThat(ledger.tryReserve(100)).isTrue();
        assertThat(ledger.tryReserve(100)).isTrue();
        assertThat(ledger.tryReserve(100)).isFalse();   // 300 > 250
        assertThat(ledger.usedToday()).isEqualTo(200);   // 거절된 예약은 기록되지 않는다
        assertThat(ledger.remainingToday()).isEqualTo(50);
        assertThat(ledger.tryReserve(50)).isTrue();
        assertThat(ledger.remainingToday()).isZero();
    }

    @Test
    void ledgerRejectsASingleCallLargerThanTheBudgetOnAFreshDay() {
        assertThat(ledger(50, at("2026-12-09T12:00:00Z")).tryReserve(100)).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM collect_quota_usage", Integer.class)).isZero();
    }

    @Test
    void quotaDayResetsAtPacificMidnight() {
        // 2026-12-09T07:59Z = 태평양 12/8 23:59, 08:01Z = 12/9 00:01 (겨울이라 UTC-8)
        assertThat(ledger(100, at("2026-12-09T07:59:00Z")).tryReserve(100)).isTrue();
        assertThat(ledger(100, at("2026-12-09T07:59:30Z")).tryReserve(1)).isFalse();  // 같은 날은 소진
        assertThat(ledger(100, at("2026-12-09T08:01:00Z")).tryReserve(100)).isTrue(); // 날짜가 바뀌어 새로 시작
    }

    @Test
    void exhaustedResponseForYesterdayDoesNotBlockTheNewDay() {
        // 태평양 자정 직전에 예약한 호출의 소진 응답이 자정 뒤에 도착한 경우
        JdbcQuotaLedger beforeMidnight = ledger(8000, at("2026-12-09T07:59:00Z"));
        java.time.LocalDate reservedDay = beforeMidnight.currentDay();
        JdbcQuotaLedger afterMidnight = ledger(8000, at("2026-12-09T08:01:00Z"));

        afterMidnight.markExhausted(reservedDay);

        assertThat(afterMidnight.currentDay()).isNotEqualTo(reservedDay);
        assertThat(afterMidnight.tryReserve(100)).isTrue(); // 새 날짜는 막히지 않는다
        assertThat(beforeMidnight.tryReserve(1)).isFalse(); // 예약한 날짜는 계속 막힌다
    }

    @Test
    void markExhaustedFillsTodayToTheDailyLimit() {
        JdbcQuotaLedger ledger = ledger(8000, at("2026-12-09T12:00:00Z"));
        ledger.tryReserve(100);

        ledger.markExhaustedToday();

        assertThat(ledger.usedToday()).isEqualTo(10_000);
        assertThat(ledger.tryReserve(1)).isFalse();
        assertThat(ledger.remainingToday()).isZero();
    }

    @Test
    void searchLogRemembersRecentUse() {
        JdbcSearchLog log = new JdbcSearchLog(jdbc);
        log.record(SearchLog.Kind.SEARCH, "반려견 감동", 100, 50, 7);

        Clock now = Clock.systemUTC();
        assertThat(log.usedWithin(SearchLog.Kind.SEARCH, "반려견 감동", Duration.ofDays(30), now)).isTrue();
        assertThat(log.usedWithin(SearchLog.Kind.SEARCH, "다른 검색어", Duration.ofDays(30), now)).isFalse();
        assertThat(log.usedWithin(SearchLog.Kind.PLAYLIST, "반려견 감동", Duration.ofDays(30), now)).isFalse();
        assertThat(log.usedSince(SearchLog.Kind.SEARCH, "반려견 감동", Instant.now().plusSeconds(60))).isFalse();
    }

    @Test
    void storeFindsExistingIdsCountsChannelAndSurvivesDuplicateInsert() {
        JdbcVideoStore store = new JdbcVideoStore(jdbc, videos);
        Video first = new Video("store000001", "첫 영상");
        first.setChannel("채널A");
        assertThat(store.saveNew(first)).isTrue();

        assertThat(store.findExistingYoutubeIds(List.of("store000001", "store000002"))).containsExactly("store000001");
        assertThat(store.findExistingYoutubeIds(List.of())).isEmpty();
        assertThat(store.countByChannel(null, "채널A")).isEqualTo(1);   // channel_id 없는 기존 행은 이름으로 센다
        assertThat(store.countByChannel(null, "채널B")).isZero();
        Video withId = new Video("store000003", "id 있는 영상");
        withId.setChannel("채널C");
        withId.setChannelId("UCccc");
        assertThat(store.saveNew(withId)).isTrue();
        assertThat(videos.findByYoutubeId("store000003").orElseThrow().getChannelId()).isEqualTo("UCccc");
        assertThat(store.countByChannel("UCccc", "채널C")).isEqualTo(1);
        assertThat(store.countByChannel("UCccc", "다른이름")).isEqualTo(1);   // 이름이 달라도 id 가 같으면 같은 채널
        assertThat(store.countByChannel("UCzzz", "채널C")).isZero();
        assertThat(store.countByChannel(null, "채널C")).isEqualTo(1);        // id 가 없는 후보는 id 있는 행도 이름으로 센다         // 이름만 같은 다른 채널은 세지 않는다
        assertThat(store.saveNew(new Video("store000001", "같은 id"))).isFalse(); // 예외 대신 false
    }

    @Test
    void fullRunWritesUntaggedRowsAndSkipsWhatIsAlreadyInTheDatabase() {
        Video old = new Video("already0001", "이미 있는 영상");
        old.setChannel("기존채널");
        videos.saveAndFlush(old);

        FakeApi api = new FakeApi();
        api.search("반려견 감동", "already0001", "fresh000001", "game0000001", "english0001")
                .video(YouTubeVideo.builder("already0001").build())
                .video(YouTubeVideo.builder("fresh000001").title("강아지의 마지막 인사").channelTitle("동물채널")
                        .durationSeconds(35).build())
                .video(YouTubeVideo.builder("game0000001").title("롤 레전드 클립").channelTitle("게임채널").build())
                .video(YouTubeVideo.builder("english0001").title("English only").channelTitle("Foreign")
                        .defaultAudioLanguage("en").build());

        CollectProperties props = TestProps.with(List.of("반려견 감동"), 5, 8000, 2);
        Clock clock = at("2026-12-09T12:00:00Z");
        JdbcQuotaLedger ledger = new JdbcQuotaLedger(jdbc, props, clock);
        api.ledger = ledger;
        CollectionService service = new CollectionService(props, api, ledger, new JdbcSearchLog(jdbc),
                new JdbcVideoStore(jdbc, videos), new CandidateFilter(props), TestKeywords.matcher(), clock);

        CollectionReport report = service.run();

        assertThat(report.saved).isEqualTo(2);
        assertThat(report.duplicatesInDb).isEqualTo(1);
        assertThat(report.rejected).containsEntry("NOT_KOREAN", 1);
        assertThat(videos.count()).isEqualTo(3);

        Video fresh = videos.findByYoutubeId("fresh000001").orElseThrow();
        assertThat(fresh.getTaggedAt()).isNull();
        assertThat(fresh.getLastCheckedAt()).isEqualTo(Instant.parse("2026-12-09T12:00:00Z"));
        assertThat(fresh.isAvailable()).isTrue();
        assertThat(fresh.getReviewStatus()).isEqualTo("pending");
        assertThat(fresh.isExcludeCandidate()).isFalse();
        assertThat(videos.findByYoutubeId("game0000001").orElseThrow().isExcludeCandidate()).isTrue();
        assertThat(videos.findByYoutubeId("already0001").orElseThrow().getTitle()).isEqualTo("이미 있는 영상");

        assertThat(ledger.usedToday()).isEqualTo(101);
        // 같은 검색을 다시 돌리면 쿨다운으로 건너뛴다
        api.searchCalls.clear();
        CollectionReport second = service.run();
        assertThat(api.searchCalls).isEmpty();
        assertThat(second.skippedByCooldown).isEqualTo(1);
    }
}
