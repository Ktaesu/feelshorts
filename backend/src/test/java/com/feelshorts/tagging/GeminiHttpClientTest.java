package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feelshorts.tagging.TagCallException.Kind;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GeminiHttpClient 를 이 프로세스 안의 가짜 HTTP 서버(localhost)에 붙여 검증한다. 실제 Gemini API 는 호출하지 않는다.
 * API 키는 테스트용 가짜 값이다.
 */
class GeminiHttpClientTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final TagRequest REQUEST = new TagRequest("abc123XYZ_0", "번아웃은 게으름이 아니에요", "테스트 채널", 42,
            null, List.of(), List.of());

    private HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();
    private final AtomicReference<String> apiKeyHeader = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String responseBody = "{}";

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            hits.incrementAndGet();
            path.set(exchange.getRequestURI().getRawPath());
            query.set(exchange.getRequestURI().getRawQuery());
            apiKeyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private GeminiHttpClient client(String apiKey) {
        TaggingProperties base = TagResponses.props(false);
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta";
        TaggingProperties props = new TaggingProperties(base.enabled(), base.batchSize(), "gemini-test-model",
                base.autoApproveEnabled(), base.autoApproveThreshold(), base.reviewAlwaysFormats(), base.schedule(),
                base.retry(), new TaggingProperties.Gemini(apiKey, baseUrl, Duration.ofSeconds(2), Duration.ofSeconds(5)),
                base.excludeKeywords(), base.queue());
        return new GeminiHttpClient(props, new SystemPrompt());
    }

    private static String candidate(String... texts) {
        StringBuilder parts = new StringBuilder();
        for (String t : texts) {
            if (parts.length() > 0) parts.append(',');
            parts.append(MAPPER.writeValueAsString(java.util.Map.of("text", t)));
        }
        return "{\"candidates\":[{\"content\":{\"parts\":[" + parts + "]}}]}";
    }

    @Test
    void sendsYoutubeLinkSystemPromptAndJsonMimeAndKeyInHeaderOnly() {
        responseBody = candidate("{\"exclude\":false}");

        String text = client("test-key-not-real").requestTags(REQUEST);

        assertThat(text).isEqualTo("{\"exclude\":false}");
        assertThat(path.get()).isEqualTo("/v1beta/models/gemini-test-model:generateContent");
        assertThat(apiKeyHeader.get()).isEqualTo("test-key-not-real");
        assertThat(query.get()).as("키는 URL 에 넣지 않는다").isNull();

        JsonNode sent = MAPPER.readTree(body.get());
        assertThat(sent.path("system_instruction").path("parts").path(0).path("text").stringValue())
                .isEqualTo(new SystemPrompt().text());
        JsonNode parts = sent.path("contents").path(0).path("parts");
        assertThat(parts.path(0).path("file_data").path("file_uri").stringValue())
                .isEqualTo("https://www.youtube.com/watch?v=abc123XYZ_0");
        String prompt = parts.path(1).path("text").stringValue();
        assertThat(prompt).contains("제목: 번아웃은 게으름이 아니에요").contains("채널명: 테스트 채널").contains("길이: 42초")
                .contains("설명: (없음)").contains("인기 댓글: (없음)");
        assertThat(sent.path("generation_config").path("response_mime_type").stringValue()).isEqualTo("application/json");
        JsonNode schema = sent.path("generation_config").path("response_schema");
        assertThat(schema.path("type").stringValue()).isEqualTo("OBJECT");
        assertThat(schema.path("properties").propertyNames()).as("8-3 의 모든 필드가 스키마에 있다").containsExactly(
                "exclude", "exclude_reason", "role", "role_confidence", "secondary_role", "topics", "flow_stage",
                "format", "keywords", "unsafe", "unsafe_reasons", "needs_review", "needs_review_reasons",
                "is_promotional", "evidence", "reason");
        assertThat(schema.path("required")).hasSize(16);
        assertThat(schema.path("properties").path("role").path("nullable").booleanValue()).isTrue();
        assertThat(schema.path("properties").path("format").path("enum")).hasSize(TagVocabulary.FORMATS.size());
        assertThat(body.get()).as("키가 본문에도 들어가면 안 된다").doesNotContain("test-key-not-real");
    }

    @Test
    void joinsTextPartsAndSkipsThoughtParts() {
        responseBody = "{\"candidates\":[{\"content\":{\"parts\":["
                + "{\"text\":\"생각 중\",\"thought\":true},{\"text\":\"{\\\"a\\\":\"},{\"text\":\"1}\"}]}}]}";
        assertThat(client("k").requestTags(REQUEST)).isEqualTo("{\"a\":1}");
    }

    @Test
    void blockedOrEmptyResponseGivesEmptyTextForTheParserToReject() {
        responseBody = "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}";
        assertThat(client("k").requestTags(REQUEST)).isEmpty();
        responseBody = "not json at all";
        assertThat(client("k").requestTags(REQUEST)).isEmpty();
    }

    @Test
    void mapsStatusCodesToErrorKinds() {
        responseBody = "{\"error\":{\"code\":503,\"status\":\"UNAVAILABLE\",\"message\":\"This model is currently experiencing high demand.\"}}";
        for (int s : new int[] {429, 500, 503, 408}) {
            status = s;
            assertThatThrownBy(() -> client("k").requestTags(REQUEST))
                    .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.RETRYABLE))
                    .hasMessageContaining("HTTP " + s);
        }
        for (int s : new int[] {400, 404}) {
            status = s;
            assertThatThrownBy(() -> client("k").requestTags(REQUEST))
                    .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.PERMANENT));
        }
        status = 401;
        assertThatThrownBy(() -> client("k").requestTags(REQUEST))
                .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FATAL));
    }

    @Test
    void forbiddenWithoutKeyClueIsForbiddenButKeyProblemIsFatal() {
        status = 403;
        // 실제 관찰: 비공개·접근 불가 영상 하나만 이렇게 거부된다 (같은 키로 다른 영상은 200)
        responseBody = "{\"error\":{\"code\":403,\"status\":\"PERMISSION_DENIED\",\"message\":\"The caller does not have permission\"}}";
        assertThatThrownBy(() -> client("k").requestTags(REQUEST))
                .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN))
                .hasMessageContaining("HTTP 403");
        for (String message : new String[] {"Your API key was reported as leaked.", "API_KEY_INVALID", "Generative Language API has not been used in project 1 before or it is disabled."}) {
            responseBody = "{\"error\":{\"code\":403,\"status\":\"PERMISSION_DENIED\",\"message\":\"" + message + "\"}}";
            assertThatThrownBy(() -> client("k").requestTags(REQUEST))
                    .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FATAL));
        }
    }

    @Test
    void errorMessageHasStatusButNotTheApiKey() {
        status = 503;
        responseBody = "{\"error\":{\"status\":\"UNAVAILABLE\",\"message\":\"high demand\"}}";
        assertThatThrownBy(() -> client("secret-looking-test-key").requestTags(REQUEST))
                .hasMessageContaining("503").hasMessageContaining("UNAVAILABLE")
                .hasMessageNotContaining("secret-looking-test-key");
    }

    @Test
    void connectionFailureIsRetryable() {
        server.stop(0);
        assertThatThrownBy(() -> client("k").requestTags(REQUEST))
                .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.RETRYABLE));
    }

    @Test
    void missingApiKeyIsFatalAndSendsNothing() {
        for (String key : new String[] {null, "", "  "}) {
            assertThatThrownBy(() -> client(key).requestTags(REQUEST))
                    .isInstanceOfSatisfying(TagCallException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FATAL));
        }
        assertThat(hits).hasValue(0);
    }

    @Test
    void propertiesToStringMasksTheKey() {
        assertThat(TagResponses.props(false).gemini().toString()).doesNotContain("test-key-not-real");
    }
}
