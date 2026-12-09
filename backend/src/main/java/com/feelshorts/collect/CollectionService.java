package com.feelshorts.collect;

import com.feelshorts.common.ExcludeKeywordMatcher;
import com.feelshorts.video.Video;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 장면·상황 검색(search.list)과 재생목록(playlistItems.list)으로 후보를 모으고, 기계 필터를 통과한 영상을 videos 에
 * 태깅 전 상태(tagged_at 비어 있음)로 저장한다. 태깅은 별도 배치가 이어서 한다.
 *
 * <p>소스(검색어·재생목록) 하나씩 "후보 → 중복 제거 → videos.list → 필터 → 저장"까지 끝낸 뒤 다음으로 넘어간다.
 * 쿼터가 중간에 바닥나도 앞에서 저장한 영상은 남는다.
 */
@Service
public class CollectionService {

    private static final Logger log = LoggerFactory.getLogger(CollectionService.class);
    private static final int LIST_CHUNK = 50;

    private final CollectProperties props;
    private final YouTubeApi api;
    private final QuotaLedger quota;
    private final SearchLog searchLog;
    private final VideoStore store;
    private final CandidateFilter filter;
    private final ExcludeKeywordMatcher excludeMatcher;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public CollectionService(CollectProperties props, YouTubeApi api, QuotaLedger quota, SearchLog searchLog,
                             VideoStore store, CandidateFilter filter, ExcludeKeywordMatcher excludeMatcher, Clock clock) {
        this.props = props;
        this.api = api;
        this.quota = quota;
        this.searchLog = searchLog;
        this.store = store;
        this.filter = filter;
        this.excludeMatcher = excludeMatcher;
        this.clock = clock;
    }

    /** 수집을 한 번 실행한다. 이미 실행 중이면 아무것도 하지 않고 그 사실만 보고서에 담는다. */
    public CollectionReport run() {
        CollectionReport report = new CollectionReport();
        if (!running.compareAndSet(false, true)) {
            report.stoppedReason = "이미 실행 중";
            log.warn("수집 배치가 이미 실행 중이라 건너뛴다");
            return report;
        }
        try {
            execute(report);
        } finally {
            try {
                report.quotaUsedToday = quota.usedToday();
            } finally {
                running.set(false); // 사용량 조회가 실패해도 실행 상태는 반드시 푼다
            }
        }
        log.info("{}", report);
        return report;
    }

    private void execute(CollectionReport report) {
        Set<String> seen = new HashSet<>();
        Set<String> counted = new HashSet<>(); // 후보 수 집계용. 조회 실패로 seen 에서 빠졌다가 다시 만나도 한 번만 센다
        Map<String, Long> channelCounts = new HashMap<>();
        int consecutiveFailures = 0;

        List<Source> sources = new ArrayList<>();
        props.queries().stream().map(q -> new Source(SearchLog.Kind.SEARCH, q)).forEach(sources::add);
        props.playlists().stream().map(p -> new Source(SearchLog.Kind.PLAYLIST, p)).forEach(sources::add);

        int searchBudget = props.maxSearchCallsPerRun();
        int playlistBudget = props.maxPlaylistCallsPerRun();
        Duration cooldown = Duration.ofDays(props.searchCooldownDays());

        for (Source source : sources) {
            boolean isSearch = source.kind == SearchLog.Kind.SEARCH;
            if (isSearch ? report.searchCalls >= searchBudget : report.playlistCalls >= playlistBudget) {
                continue; // 이 종류의 호출 상한에 도달 (설정값)
            }
            if (props.searchCooldownDays() > 0 && searchLog.usedWithin(source.kind, source.key, cooldown, clock)) {
                report.skippedByCooldown++;
                continue;
            }
            int cost = isSearch ? props.quota().searchCost() : props.quota().listCost();
            if (quota.remainingToday() < cost) {
                report.stoppedReason = "오늘 쿼터 예산 소진";
                break;
            }
            // 호출을 시도하는 순간 실행당 상한에 센다 (실패해도 쿼터는 썼다)
            if (isSearch) report.searchCalls++; else report.playlistCalls++;
            try {
                List<String> ids = isSearch ? api.searchVideoIds(source.key) : api.playlistVideoIds(source.key);
                int savedBefore = report.saved;
                try {
                    process(ids, seen, counted, channelCounts, report);
                } finally {
                    // 검색 자체는 쿼터를 썼으므로 처리 중 멈춰도 기록한다 (같은 검색을 다시 돌리지 않게)
                    searchLog.record(source.kind, source.key, cost, ids.size(), report.saved - savedBefore);
                }
                consecutiveFailures = 0; // 후보 조회·저장까지 끝난 뒤에만 초기화한다
            } catch (QuotaExhaustedException e) {
                report.stoppedReason = e.getMessage();
                break;
            } catch (YouTubeApiException e) {
                report.failedSources++;
                consecutiveFailures++;
                log.error("소스 처리 실패 ({} {}): {}", source.kind, source.key, e.getMessage());
                if (consecutiveFailures >= props.maxConsecutiveFailures()) {
                    report.stoppedReason = "연속 " + consecutiveFailures + "회 호출 실패 (YouTube API 장애로 보고 중단)";
                    break;
                }
            }
        }
    }

    /** 후보 id 들을 중복 제거 → 조회 → 필터 → 저장한다. */
    private void process(List<String> ids, Set<String> seen, Set<String> counted, Map<String, Long> channelCounts,
                         CollectionReport report) {
        List<String> fresh = new ArrayList<>();
        for (String id : ids) {
            if (!seen.add(id)) {
                report.duplicatesInRun++;
            } else {
                fresh.add(id);
                if (counted.add(id)) report.candidates++;
            }
        }
        Set<String> existing = store.findExistingYoutubeIds(fresh);
        report.duplicatesInDb += existing.size();
        fresh.removeAll(existing);

        for (int from = 0; from < fresh.size(); from += LIST_CHUNK) {
            List<String> chunk = fresh.subList(from, Math.min(from + LIST_CHUNK, fresh.size()));
            List<YouTubeVideo> videos;
            try {
                videos = api.fetchVideos(chunk);
            } catch (RuntimeException e) {
                // 조회하지 못한 id 는 이번 실행에서 다른 검색 결과로 다시 만나면 처리할 수 있게 남겨 둔다
                seen.removeAll(fresh.subList(from, fresh.size()));
                throw e;
            }
            report.missing += chunk.size() - videos.size();
            for (YouTubeVideo v : videos) {
                saveIfAccepted(v, channelCounts, report);
            }
        }
    }

    private boolean saveIfAccepted(YouTubeVideo v, Map<String, Long> channelCounts, CollectionReport report) {
        CandidateFilter.Decision decision = filter.evaluate(v);
        if (!decision.accepted()) {
            report.reject(decision.reject().name());
            return false;
        }
        String channel = truncate(v.channelTitle(), 255);
        int limit = props.filter().maxPerChannel();
        long count = 0;
        // 상한 집계 키: 채널 id (없으면 이름). 이름이 같은 다른 채널과 섞이지 않는다.
        String channelKey = v.channelId() != null && !v.channelId().isBlank() ? v.channelId() : channel;
        if (limit > 0 && channelKey != null) {
            count = channelCounts.computeIfAbsent(channelKey, k -> store.countByChannel(v.channelId(), channel));
            if (count >= limit) {
                report.reject("CHANNEL_LIMIT");
                return false;
            }
        }

        Video video = new Video(v.id(), v.title() == null ? "" : v.title());
        video.setChannel(channel);
        video.setChannelId(truncate(v.channelId(), 64));
        video.setDuration(v.durationSeconds());
        video.setExcludeCandidate(excludeMatcher.matches(v.title(), v.channelTitle(), v.description()));
        video.setNeedsReview(decision.needsHumanCheck());
        video.setLastCheckedAt(clock.instant());
        video.setAvailable(true);
        // review_status 는 기본값 pending, tagged_at 은 비워 둔다 (태깅 배치 대상)
        if (!store.saveNew(video)) {
            report.duplicatesInDb++; // 조회와 저장 사이에 다른 실행이 넣었다
            return false;
        }
        if (limit > 0 && channelKey != null) {
            channelCounts.put(channelKey, count + 1);
            // channel_id 없는 행은 같은 이름의 id 있는 채널 집계에도 들어간다. 캐시한 값이 SQL 집계와 어긋나지 않게 비운다.
            if (video.getChannelId() == null) channelCounts.keySet().removeIf(k -> !k.equals(channelKey));
        }
        report.saved++;
        if (video.isExcludeCandidate()) report.excludeCandidates++;
        if (video.isNeedsReview()) report.needsHumanCheck++;
        return true;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private record Source(SearchLog.Kind kind, String key) {
    }
}
