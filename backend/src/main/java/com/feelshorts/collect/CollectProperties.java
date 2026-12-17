package com.feelshorts.collect;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 수집 배치 설정 (feelshorts.collect.*). 값의 근거는 HANDOVER "영상 수집 결정"과 docs/tag-guide.md 8-4.
 * API 키는 환경변수 YOUTUBE_API_KEY 에서만 온다. 코드나 yml 에 값을 쓰지 않는다.
 */
@ConfigurationProperties("feelshorts.collect")
public record CollectProperties(
        /** @Scheduled 배치를 켠다. 꺼져 있어도 수동 실행(run-once)은 된다. */
        @DefaultValue("false") boolean enabled,
        /** 앱을 띄우면서 한 번 수집하고 종료한다: --feelshorts.collect.run-once=true */
        @DefaultValue("false") boolean runOnce,
        @DefaultValue("0 0 4 * * *") String cron,
        @DefaultValue("Asia/Seoul") String zone,
        @DefaultValue("") String apiKey,
        @DefaultValue("https://www.googleapis.com/youtube/v3") String baseUrl,
        @DefaultValue("KR") String regionCode,
        @DefaultValue("ko") String relevanceLanguage,
        /** 장면·상황 검색어. 한 번 실행에서 위에서부터 maxSearchCallsPerRun 개까지만 쓴다. */
        @DefaultValue List<String> queries,
        /** 업로드 재생목록(UU...)이나 큐레이션 재생목록 id. 호출당 1유닛. */
        @DefaultValue List<String> playlists,
        /** 한 번 실행에서 search.list 를 시도하는 검색어 수 상한 (소스 단위). 일시 오류 재시도는 세지 않고, 재시도까지 포함한 실제 사용량은 하루 쿼터 예산(quota.daily-budget)이 막는다. */
        @DefaultValue("20") int maxSearchCallsPerRun,
        @DefaultValue("5") int maxPlaylistCallsPerRun,
        /** 이 기간 안에 이미 쓴 검색어·재생목록은 건너뛴다. 0 이면 건너뛰지 않는다. */
        @DefaultValue("30") int searchCooldownDays,
        /** 소스 처리가 이만큼 연속으로 (재시도 끝에) 실패하면 API 장애로 보고 이번 실행을 멈춘다. */
        @DefaultValue("3") int maxConsecutiveFailures,
        @DefaultValue Quota quota,
        @DefaultValue Retry retry,
        @DefaultValue Filter filter) {

    public record Quota(
            /** YouTube 의 일일 한도. 쿼터 소진 응답을 받으면 오늘 사용량을 이 값으로 채운다. */
            @DefaultValue("10000") int dailyLimit,
            /** 수집 배치가 하루에 쓸 수 있는 상한. 한도보다 낮게 둬서 갱신 배치 몫을 남긴다. */
            @DefaultValue("8000") int dailyBudget,
            @DefaultValue("100") int searchCost,
            @DefaultValue("1") int listCost) {
    }

    /** 재시도 대기. 처음 호출 뒤 backoff 의 개수만큼 다시 시도한다(기본 5회 호출). */
    public record Retry(
            @DefaultValue({"PT5S", "PT15S", "PT30S", "PT60S"}) List<Duration> backoff,
            @DefaultValue("PT10S") Duration connectTimeout,
            @DefaultValue("PT30S") Duration readTimeout) {
    }

    /**
     * 기계 필터 기준. 최소 길이·조회수·좋아요율·댓글 수·채널당 상한은 0 이면 끈다.
     * 최대 길이(maxDurationSeconds)는 양수여야 한다: 0 으로 두면 모든 영상이 너무 길다고 탈락한다.
     */
    public record Filter(
            @DefaultValue("8") int minDurationSeconds,
            /** 이 길이 초과는 버린다 (쇼츠 판별 180초, HANDOVER). */
            @DefaultValue("180") int maxDurationSeconds,
            /** 이 길이 초과 ~ 최대는 저장하되 needs_review 로 사람 확인을 받는다 (README 2번 필터). */
            @DefaultValue("60") int humanCheckAboveSeconds,
            @DefaultValue("50000") long minViews,
            @DefaultValue("0.01") double minLikeRatio,
            @DefaultValue("50") long minComments,
            @DefaultValue("2") int maxPerChannel,
            /** embed 가로/세로 비율이 이 값을 넘으면 가로 영상으로 보고 버린다 (1.0 = 정사각형까지 허용). 0 이면 끈다. 크기를 모르면 통과. */
            @DefaultValue("1.0") double maxAspectRatio) {
    }
}
