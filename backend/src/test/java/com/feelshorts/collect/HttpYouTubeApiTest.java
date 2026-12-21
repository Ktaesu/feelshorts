package com.feelshorts.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feelshorts.collect.Fakes.FakeLedger;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * HttpYouTubeApi 를 localhost 의 가짜 서버로 검증한다. 실제 YouTube 로는 나가지 않는다 (테스트 키는 가짜 값).
 */
class HttpYouTubeApiTest {

    private static final String KEY = "TEST-KEY-abc123-not-real";

    private HttpServer server;
    private final List<String> requestUris = new CopyOnWriteArrayList<>();
    private final List<String> keyHeaders = new CopyOnWriteArrayList<>();
    /** 요청 번호(1부터)를 받아 {상태 코드, 본문} 을 돌려준다. */
    private volatile Function<Integer, Object[]> responder = n -> new Object[] {200, "{}"};
    private volatile boolean stallBody;
    private final List<Duration> sleeps = new ArrayList<>();
    private FakeLedger ledger = new FakeLedger(8000);

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            requestUris.add(ex.getRequestURI().toString());
            keyHeaders.add(ex.getRequestHeaders().getFirst("x-goog-api-key"));
            if (stallBody) { // 헤더는 보내고 본문은 멈춘다
                ex.sendResponseHeaders(200, 100);
                ex.getResponseBody().write("{\"it".getBytes(StandardCharsets.UTF_8));
                ex.getResponseBody().flush();
                try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
                ex.close();
                return;
            }
            Object[] r = responder.apply(requestUris.size());
            byte[] body = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
            ex.sendResponseHeaders((Integer) r[0], body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool()); // 본문이 멈춘 요청이 다음 요청을 막지 않게 한다
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private HttpYouTubeApi api() {
        return api("http://127.0.0.1:" + server.getAddress().getPort(), KEY);
    }

    private HttpYouTubeApi api(String baseUrl, String key) {
        return new HttpYouTubeApi(TestProps.forServer(baseUrl, key), ledger, sleeps::add, JsonMapper.builder().build());
    }

    private static String error(int code, String reason) {
        return "{\"error\":{\"code\":" + code + ",\"errors\":[{\"reason\":\"" + reason + "\"}]}}";
    }

    @Test
    void fetchCommentsParsesTopLevelCommentsAndKeepsKeyInHeader() {
        responder = n -> new Object[] {200, """
                {"items":[
                  {"snippet":{"topLevelComment":{"snippet":{"authorDisplayName":"@하나","textDisplay":"너무 슬퍼요\\n눈물 나요",
                      "likeCount":12,"publishedAt":"2026-12-01T03:00:00Z"}}}},
                  {"snippet":{"topLevelComment":{"snippet":{"authorDisplayName":"둘","textDisplay":"  ","likeCount":1}}}},
                  {"snippet":{"topLevelComment":{"snippet":{"textDisplay":"작성자 없음"}}}}]}"""};

        List<YouTubeComment> comments = api().fetchComments("vid12345678", 20);

        assertThat(comments).hasSize(2); // 빈 본문은 버린다
        assertThat(comments.get(0)).isEqualTo(new YouTubeComment("@하나", "너무 슬퍼요\n눈물 나요", 12, "2026-12-01T03:00:00Z"));
        assertThat(comments.get(1).author()).isNull();
        assertThat(comments.get(1).likeCount()).isZero();
        String uri = URLDecoder.decode(requestUris.get(0), StandardCharsets.UTF_8);
        assertThat(uri).contains("/commentThreads?").contains("videoId=vid12345678").contains("order=relevance")
                .contains("textFormat=plainText").contains("maxResults=20").doesNotContain(KEY);
        assertThat(keyHeaders.get(0)).isEqualTo(KEY);
        assertThat(ledger.usedToday()).isEqualTo(1);
    }

    @Test
    void fetchCommentsOnDisabledVideoThrowsCommentsDisabledWithoutRetry() {
        responder = n -> new Object[] {403, error(403, "commentsDisabled")};

        assertThatThrownBy(() -> api().fetchComments("vid12345678", 20)).isInstanceOf(CommentsDisabledException.class);

        assertThat(requestUris).hasSize(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void searchSendsExpectedParamsAndKeyOnlyInHeader() {
        responder = n -> new Object[] {200, """
                {"items":[{"id":{"kind":"youtube#video","videoId":"abc"}},{"id":{"videoId":"def"}},
                          {"id":{"kind":"youtube#channel","channelId":"UC1"}}]}"""};

        List<String> ids = api().searchVideoIds("울고 싶은 날 보는 영상");

        assertThat(ids).containsExactly("abc", "def"); // 영상이 아닌 항목은 무시
        String uri = URLDecoder.decode(requestUris.get(0), StandardCharsets.UTF_8);
        assertThat(uri).startsWith("/search?").contains("q=울고 싶은 날 보는 영상").contains("order=viewCount")
                .contains("videoDuration=short").contains("videoEmbeddable=true").contains("type=video")
                .contains("regionCode=KR").contains("relevanceLanguage=ko").contains("maxResults=50");
        assertThat(requestUris.get(0)).doesNotContain(KEY).doesNotContain("key=");
        assertThat(keyHeaders.get(0)).isEqualTo(KEY);
        assertThat(ledger.used).isEqualTo(100); // search.list 는 100유닛
    }

    @Test
    void fetchVideosParsesStatusStatisticsAndDuration() {
        responder = n -> new Object[] {200, """
                {"items":[
                 {"id":"v1","snippet":{"title":"제목1","description":"설명","channelId":"UC1","channelTitle":"채널1",
                   "defaultAudioLanguage":"ko","liveBroadcastContent":"none"},
                  "contentDetails":{"duration":"PT1M5S"},
                  "player":{"embedHtml":"<iframe></iframe>","embedHeight":720,"embedWidth":405},
                  "statistics":{"viewCount":"120000","likeCount":"3000","commentCount":"250"},
                  "status":{"privacyStatus":"public","uploadStatus":"processed","embeddable":true,"madeForKids":false}},
                 {"id":"v2","snippet":{"title":"제목2","channelTitle":"채널2"},
                  "contentDetails":{"duration":"PT45S","regionRestriction":{"blocked":["KR","US"]}},
                  "statistics":{"viewCount":"10"},
                  "status":{"privacyStatus":"public","uploadStatus":"processed","embeddable":false,
                            "madeForKids":false,"selfDeclaredMadeForKids":true}}]}"""};

        List<YouTubeVideo> videos = api().fetchVideos(List.of("v1", "v2"));

        assertThat(videos).hasSize(2);
        YouTubeVideo v1 = videos.get(0);
        assertThat(v1.durationSeconds()).isEqualTo(65);
        assertThat(v1.embeddable()).isTrue();
        assertThat(v1.madeForKids()).isFalse();
        assertThat(v1.viewCount()).isEqualTo(120_000L);
        assertThat(v1.likeCount()).isEqualTo(3000L);
        assertThat(v1.commentCount()).isEqualTo(250L);
        assertThat(v1.defaultAudioLanguage()).isEqualTo("ko");
        assertThat(v1.blockedInRegion()).isFalse();
        assertThat(v1.embedWidth()).isEqualTo(405);
        assertThat(v1.embedHeight()).isEqualTo(720);
        YouTubeVideo v2 = videos.get(1);
        assertThat(v2.embedWidth()).isNull(); // player 가 없으면 모른다
        assertThat(v2.embeddable()).isFalse();
        assertThat(v2.madeForKids()).isTrue();     // selfDeclaredMadeForKids 도 어린이용으로 본다
        assertThat(v2.likeCount()).isNull();        // 좋아요 숨김
        assertThat(v2.commentCount()).isNull();     // 댓글 꺼짐
        assertThat(v2.blockedInRegion()).isTrue();
        assertThat(URLDecoder.decode(requestUris.get(0), StandardCharsets.UTF_8))
                .contains("id=v1,v2").contains("part=snippet,contentDetails,statistics,status,player").contains("maxWidth=720").contains("maxHeight=720");
        assertThat(ledger.used).isEqualTo(1); // videos.list 는 1유닛
    }

    @Test
    void playlistItemsReturnsVideoIdsForOneUnit() {
        responder = n -> new Object[] {200, "{\"items\":[{\"contentDetails\":{\"videoId\":\"p1\"}},{\"contentDetails\":{\"videoId\":\"p2\"}}]}"};

        assertThat(api().playlistVideoIds("UUabc")).containsExactly("p1", "p2");
        assertThat(ledger.used).isEqualTo(1);
    }

    @Test
    void tooManyIdsForOneListCallIsRejected() {
        List<String> ids = java.util.stream.IntStream.range(0, 51).mapToObj(i -> "v" + i).toList();
        assertThatThrownBy(() -> api().fetchVideos(ids)).isInstanceOf(IllegalArgumentException.class);
        assertThat(requestUris).isEmpty();
    }

    // ---- 재시도와 실패 ----

    @Test
    void bodyThatStallsAfterHeadersTimesOutAndIsRetried() {
        stallBody = true;
        HttpYouTubeApi stalled = new HttpYouTubeApi(
                TestProps.forServer("http://127.0.0.1:" + server.getAddress().getPort(), KEY, Duration.ofMillis(300)),
                ledger, sleeps::add, JsonMapper.builder().build());

        assertThatThrownBy(() -> stalled.searchVideoIds("q"))
                .isInstanceOf(YouTubeApiException.class).hasMessageContaining("3회");
        assertThat(requestUris).hasSize(3);
        assertThat(sleeps).hasSize(2);
    }

    @Test
    void truncatedJsonIsRetriedThenSucceeds() {
        responder = n -> n < 2 ? new Object[] {200, "{\"items\":["}
                : new Object[] {200, "{\"items\":[{\"id\":{\"videoId\":\"ok\"}}]}"};

        assertThat(api().searchVideoIds("q")).containsExactly("ok");
        assertThat(requestUris).hasSize(2);
    }

    @Test
    void truncatedJsonEveryTimeBecomesApiExceptionWithoutBody() {
        responder = n -> new Object[] {200, "{\"items\":[SECRET-BODY"};

        assertThatThrownBy(() -> api().searchVideoIds("q"))
                .isInstanceOf(YouTubeApiException.class)
                .hasMessageContaining("파싱").hasMessageNotContaining("SECRET-BODY");
        assertThat(requestUris).hasSize(3);
    }

    @Test
    void retriesServerErrorsWithBackoffThenSucceeds() {
        responder = n -> n < 3 ? new Object[] {503, error(503, "backendError")}
                : new Object[] {200, "{\"items\":[{\"id\":{\"videoId\":\"ok\"}}]}"};

        List<String> ids = api().searchVideoIds("q");

        assertThat(ids).containsExactly("ok");
        assertThat(requestUris).hasSize(3);
        assertThat(sleeps).containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(15));
        assertThat(ledger.used).isEqualTo(300); // 재시도도 쿼터를 센다 (보수적으로)
    }

    @Test
    void givesUpAfterBackoffIsExhausted_withoutLeakingKey() {
        responder = n -> new Object[] {500, error(500, "backendError")};

        assertThatThrownBy(() -> api().fetchVideos(List.of("v1")))
                .isInstanceOf(YouTubeApiException.class)
                .hasMessageContaining("HTTP 500").hasMessageContaining("3회")
                .hasMessageNotContaining(KEY)
                .extracting(e -> ((YouTubeApiException) e).status()).isEqualTo(500);
        assertThat(requestUris).hasSize(3);
    }

    @Test
    void rateLimitIsRetriedButQuotaExceededIsNot() {
        responder = n -> n == 1 ? new Object[] {403, error(403, "rateLimitExceeded")}
                : new Object[] {200, "{\"items\":[]}"};
        assertThat(api().searchVideoIds("q")).isEmpty();
        assertThat(requestUris).hasSize(2);
    }

    @Test
    void quotaExceededStopsImmediatelyAndBlocksFurtherCallsToday() {
        responder = n -> new Object[] {403, error(403, "quotaExceeded")};
        HttpYouTubeApi api = api();

        assertThatThrownBy(() -> api.searchVideoIds("q")).isInstanceOf(QuotaExhaustedException.class);
        assertThat(requestUris).hasSize(1);   // 재시도 없음
        assertThat(sleeps).isEmpty();
        assertThat(ledger.used).isEqualTo(ledger.budget); // 오늘 사용량을 채워 둔다

        assertThatThrownBy(() -> api.fetchVideos(List.of("v1"))).isInstanceOf(QuotaExhaustedException.class);
        assertThat(requestUris).hasSize(1);   // 두 번째는 HTTP 요청조차 안 나간다
    }

    @Test
    void otherClientErrorsAreNotRetried() {
        responder = n -> new Object[] {400, error(400, "badRequest")};

        assertThatThrownBy(() -> api().searchVideoIds("q")).isInstanceOf(YouTubeApiException.class)
                .hasMessageContaining("badRequest");
        assertThat(requestUris).hasSize(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void doesNotCallWhenBudgetIsInsufficient() {
        ledger = new FakeLedger(99);

        assertThatThrownBy(() -> api().searchVideoIds("q")).isInstanceOf(QuotaExhaustedException.class);
        assertThat(requestUris).isEmpty();
        assertThat(ledger.used).isZero();
    }

    @Test
    void networkErrorsAreRetriedAndMessageHasNoUrlOrKey() throws IOException {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) {
            closedPort = s.getLocalPort();
        }
        HttpYouTubeApi api = api("http://127.0.0.1:" + closedPort, KEY);

        assertThatThrownBy(() -> api.fetchVideos(List.of("v1")))
                .isInstanceOf(YouTubeApiException.class)
                .hasMessageContaining("네트워크 오류").hasMessageNotContaining(KEY).hasMessageNotContaining("127.0.0.1");
        assertThat(sleeps).hasSize(2);
    }

    @Test
    void missingApiKeyFailsWithoutCalling() {
        assertThatThrownBy(() -> api("http://127.0.0.1:" + server.getAddress().getPort(), "").searchVideoIds("q"))
                .isInstanceOf(YouTubeApiException.class).hasMessageContaining("YOUTUBE_API_KEY");
        assertThat(requestUris).isEmpty();
        assertThat(ledger.used).isZero();
    }
}
