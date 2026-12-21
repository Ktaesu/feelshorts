package com.feelshorts.collect;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * YouTube Data API v3 (search.list, playlistItems.list, videos.list, commentThreads.list).
 *
 * <ul>
 *   <li>API 키는 요청 헤더(x-goog-api-key)로만 보낸다. URL 에 넣으면 예외 메시지나 로그에 키가 남을 수 있다.
 *   <li>호출 직전에 쿼터를 예약한다(재시도도 한 번씩 센다). 예산이 없으면 호출하지 않고 {@link QuotaExhaustedException}.
 *   <li>네트워크 오류, 429, 5xx, 초당 한도(rateLimitExceeded)는 backoff 만큼 재시도한다. 쿼터 소진(quotaExceeded)은
 *       재시도하지 않고 오늘 사용량을 한도로 채운 뒤 멈춘다. 그 밖의 4xx 는 재시도해도 소용없어 바로 실패시킨다.
 *   <li>로그와 예외에는 경로·상태 코드·오류 이유만 남기고 요청 URL 이나 키는 남기지 않는다.
 * </ul>
 */
public class HttpYouTubeApi implements YouTubeApi {

    private static final Logger log = LoggerFactory.getLogger(HttpYouTubeApi.class);
    private static final int MAX_IDS_PER_LIST = 50;

    private final CollectProperties props;
    private final QuotaLedger ledger;
    private final CollectSleeper sleeper;
    private final JsonMapper mapper;
    private final HttpClient http;

    public HttpYouTubeApi(CollectProperties props, QuotaLedger ledger, CollectSleeper sleeper, JsonMapper mapper) {
        this.props = props;
        this.ledger = ledger;
        this.sleeper = sleeper;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(props.retry().connectTimeout()).build();
    }

    @Override
    public List<String> searchVideoIds(String query) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("part", "snippet");
        params.put("type", "video");
        params.put("q", query);
        params.put("order", "viewCount");
        params.put("videoDuration", "short");
        params.put("videoEmbeddable", "true");
        params.put("regionCode", props.regionCode());
        params.put("relevanceLanguage", props.relevanceLanguage());
        params.put("maxResults", "50");
        JsonNode root = get("search", params, props.quota().searchCost());
        List<String> ids = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            String id = text(item.path("id").path("videoId"));
            if (id != null) ids.add(id);
        }
        return ids;
    }

    @Override
    public List<String> playlistVideoIds(String playlistId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("part", "contentDetails");
        params.put("playlistId", playlistId);
        params.put("maxResults", "50");
        JsonNode root = get("playlistItems", params, props.quota().listCost());
        List<String> ids = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            String id = text(item.path("contentDetails").path("videoId"));
            if (id != null) ids.add(id);
        }
        return ids;
    }

    @Override
    public List<YouTubeVideo> fetchVideos(List<String> ids) {
        if (ids.isEmpty()) return List.of();
        if (ids.size() > MAX_IDS_PER_LIST) {
            throw new IllegalArgumentException("videos.list 는 id 를 " + MAX_IDS_PER_LIST + "개까지만 받는다: " + ids.size());
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("part", "snippet,contentDetails,statistics,status,player");
        // 영상 비율대로 줄인 embed 크기를 받기 위한 상한 (쇼츠 판별용). part 를 더해도 videos.list 는 1유닛이다
        params.put("maxWidth", "720");
        params.put("maxHeight", "720");
        params.put("id", String.join(",", ids));
        params.put("maxResults", String.valueOf(MAX_IDS_PER_LIST));
        JsonNode root = get("videos", params, props.quota().listCost());
        List<YouTubeVideo> videos = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            YouTubeVideo v = parseVideo(item);
            if (v != null) videos.add(v);
        }
        return videos;
    }

    @Override
    public List<YouTubeComment> fetchComments(String videoId, int maxResults) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("part", "snippet");
        params.put("videoId", videoId);
        params.put("order", "relevance");
        params.put("textFormat", "plainText");
        params.put("maxResults", String.valueOf(Math.max(1, Math.min(100, maxResults))));
        JsonNode root = get("commentThreads", params, props.quota().listCost());
        List<YouTubeComment> comments = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            JsonNode c = item.path("snippet").path("topLevelComment").path("snippet");
            String text = text(c.path("textDisplay"));
            if (text == null || text.isBlank()) continue;
            Long likes = number(c.path("likeCount"));
            comments.add(new YouTubeComment(
                    text(c.path("authorDisplayName")), text, likes == null ? 0 : likes, text(c.path("publishedAt"))));
        }
        return comments;
    }

    private YouTubeVideo parseVideo(JsonNode item) {
        String id = text(item.path("id"));
        if (id == null) return null;
        JsonNode snippet = item.path("snippet");
        JsonNode status = item.path("status");
        JsonNode stats = item.path("statistics");
        JsonNode content = item.path("contentDetails");
        boolean selfDeclared = bool(status.path("selfDeclaredMadeForKids")) == Boolean.TRUE;
        Boolean madeForKids = bool(status.path("madeForKids"));
        if (selfDeclared) madeForKids = Boolean.TRUE;
        return new YouTubeVideo(
                id,
                text(snippet.path("title")),
                text(snippet.path("description")),
                text(snippet.path("channelId")),
                text(snippet.path("channelTitle")),
                text(snippet.path("defaultLanguage")),
                text(snippet.path("defaultAudioLanguage")),
                seconds(text(content.path("duration"))),
                bool(status.path("embeddable")),
                madeForKids,
                text(status.path("privacyStatus")),
                text(status.path("uploadStatus")),
                text(snippet.path("liveBroadcastContent")),
                blockedIn(content.path("regionRestriction"), props.regionCode()),
                number(stats.path("viewCount")),
                number(stats.path("likeCount")),
                number(stats.path("commentCount")),
                integer(item.path("player").path("embedWidth")),
                integer(item.path("player").path("embedHeight")));
    }

    // ---- HTTP + 재시도 ----

    private JsonNode get(String path, Map<String, String> params, int cost) {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new YouTubeApiException("YOUTUBE_API_KEY 가 설정되지 않았다", 0);
        }
        URI uri = URI.create(props.baseUrl() + "/" + path + "?" + query(params));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(props.retry().readTimeout())
                .header("x-goog-api-key", props.apiKey())
                .header("Accept", "application/json")
                .GET().build();

        List<Duration> backoff = props.retry().backoff();
        int maxAttempts = backoff.size() + 1;
        for (int attempt = 1; ; attempt++) {
            java.time.LocalDate reservedDay = ledger.currentDay();
            if (!ledger.tryReserve(cost)) {
                throw new QuotaExhaustedException("오늘 쿼터 예산을 다 썼다 (" + path + " 호출 안 함, 사용 "
                        + ledger.usedToday() + "유닛)");
            }
            String failure;
            int status = 0;
            try {
                HttpResponse<String> response = send(request);
                status = response.statusCode();
                if (status == 200) {
                    try {
                        return mapper.readTree(response.body());
                    } catch (JacksonException e) {
                        // 본문이 잘린 200 응답. 본문은 메시지에 넣지 않고 다시 시도한다
                        failure = "응답 JSON 파싱 오류 " + e.getClass().getSimpleName();
                    }
                } else {
                    String reason = errorReason(response.body());
                    if (status == 403 && isQuotaReason(reason)) {
                        ledger.markExhausted(reservedDay);
                        log.error("YouTube 쿼터 소진 응답 ({}): 오늘은 더 호출하지 않는다", path);
                        throw new QuotaExhaustedException("YouTube 가 쿼터 소진을 알렸다 (" + path + ", " + reason + ")");
                    }
                    if (status == 403 && "commentsDisabled".equals(reason)) {
                        throw new CommentsDisabledException("댓글이 꺼진 영상 (" + path + ")");
                    }
                    if (!isRetryable(status, reason)) {
                        throw new YouTubeApiException("YouTube API 오류: " + path + " HTTP " + status
                                + (reason == null ? "" : " " + reason), status);
                    }
                    failure = "HTTP " + status + (reason == null ? "" : " " + reason);
                }
            } catch (IOException e) {
                failure = "네트워크 오류 " + e.getClass().getSimpleName(); // 메시지에 URL 이 들어갈 수 있어 클래스 이름만 남긴다
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new YouTubeApiException("YouTube API 호출이 중단됐다: " + path, 0, e);
            }
            if (attempt >= maxAttempts) {
                log.error("YouTube {} 호출 실패, {}회 시도 후 포기: {}", path, attempt, failure);
                throw new YouTubeApiException("YouTube API 호출 실패: " + path + " " + failure
                        + " (" + attempt + "회 시도)", status);
            }
            Duration wait = backoff.get(attempt - 1);
            log.warn("YouTube {} 호출 실패 ({}), {}초 뒤 재시도 {}/{}", path, failure, wait.toSeconds(), attempt, maxAttempts - 1);
            try {
                sleeper.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new YouTubeApiException("재시도 대기 중 중단됐다: " + path, 0, e);
            }
        }
    }

    /**
     * 응답 본문을 다 받을 때까지 readTimeout 안에 끝나야 한다. HttpRequest.timeout 은 응답 헤더까지만 적용되므로
     * 본문이 중간에 멈추는 경우를 위해 전체에 기한을 둔다. 넘기면 요청을 취소하고 IOException 으로 재시도 경로에 태운다.
     */
    private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
        var future = http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            return future.get(props.retry().readTimeout().toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            future.cancel(true); // 대기가 중단돼도 진행 중인 요청은 남기지 않는다
            throw e;
        } catch (java.util.concurrent.TimeoutException e) {
            future.cancel(true);
            throw new java.net.http.HttpTimeoutException("응답 수신 시간 초과");
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) throw io;
            if (cause instanceof RuntimeException re) throw re;
            throw new IOException(cause);
        }
    }

    private static boolean isRetryable(int status, String reason) {
        if (status == 429 || status >= 500) return true;
        return status == 403 && ("rateLimitExceeded".equals(reason) || "userRateLimitExceeded".equals(reason));
    }

    private static boolean isQuotaReason(String reason) {
        return "quotaExceeded".equals(reason) || "dailyLimitExceeded".equals(reason);
    }

    private String errorReason(String body) {
        try {
            JsonNode first = mapper.readTree(body).path("error").path("errors").path(0);
            String reason = text(first.path("reason"));
            if (reason != null) return reason;
            return text(mapper.readTree(body).path("error").path("status"));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String query(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    // ---- JSON 헬퍼 ----

    private static String text(JsonNode n) {
        return n == null || n.isMissingNode() || n.isNull() ? null : n.asString();
    }

    private static Boolean bool(JsonNode n) {
        return n == null || n.isMissingNode() || n.isNull() ? null : n.asBoolean();
    }

    /** 통계 값은 문자열("12345")로 온다. 숨겨졌거나 꺼져 있으면 필드가 없어 null. */
    private static Long number(JsonNode n) {
        String s = text(n);
        if (s == null) return null;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer integer(JsonNode n) {
        Long v = number(n);
        return v == null || v <= 0 || v > Integer.MAX_VALUE ? null : v.intValue();
    }

    /** ISO-8601 길이(PT1M5S)를 초로. 파싱할 수 없으면 null. */
    static Integer seconds(String iso) {
        if (iso == null) return null;
        try {
            return (int) Duration.parse(iso).toSeconds();
        } catch (RuntimeException e) {
            return null;
        }
    }

    static boolean blockedIn(JsonNode restriction, String region) {
        if (restriction == null || restriction.isMissingNode()) return false;
        for (JsonNode r : restriction.path("blocked")) {
            if (region.equalsIgnoreCase(r.asString())) return true;
        }
        JsonNode allowed = restriction.path("allowed");
        if (allowed.isArray()) {
            for (JsonNode r : allowed) {
                if (region.equalsIgnoreCase(r.asString())) return false;
            }
            return true;
        }
        return false;
    }
}
