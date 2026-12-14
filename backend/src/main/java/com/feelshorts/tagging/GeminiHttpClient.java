package com.feelshorts.tagging;

import com.feelshorts.tagging.TagCallException.Kind;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini generateContent REST 호출. 유튜브 링크를 file_data 로 넣어 모델이 영상을 직접 보게 한다
 * (docs/experiments/gemini-ab-test-2026-12-02.md). API 키는 헤더(x-goog-api-key)로만 보내고 URL·로그에 넣지 않는다.
 * 재시도는 하지 않는다 ({@link TagCallRetrier} 가 한다).
 *
 * <p>구조화 출력 스키마(response_schema)는 아직 쓰지 않는다. 응답은 JSON MIME 으로만 요청하고 {@link TagResponseParser} 가 검증한다.
 */
@Component
public class GeminiHttpClient implements VideoTagClient {

    private final TaggingProperties props;
    private final SystemPrompt systemPrompt;
    private final HttpClient http;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public GeminiHttpClient(TaggingProperties props, SystemPrompt systemPrompt) {
        this.props = props;
        this.systemPrompt = systemPrompt;
        this.http = HttpClient.newBuilder().connectTimeout(props.gemini().connectTimeout()).build();
    }

    @Override
    public String requestTags(TagRequest request) {
        if (!props.gemini().hasApiKey()) {
            throw new TagCallException(Kind.FATAL, "GEMINI_API_KEY 가 설정되지 않음");
        }
        HttpRequest httpRequest = HttpRequest.newBuilder(endpoint())
                .timeout(props.gemini().requestTimeout())
                .header("Content-Type", "application/json; charset=utf-8")
                .header("x-goog-api-key", props.gemini().apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(requestBody(request), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new TagCallException(Kind.RETRYABLE, "Gemini 호출 시간 초과", e);
        } catch (IOException e) {
            throw new TagCallException(Kind.RETRYABLE, "Gemini 호출 네트워크 오류: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TagCallException(Kind.FATAL, "Gemini 호출 중 중단됨", e);
        }

        int status = response.statusCode();
        if (status == 200) {
            return extractText(response.body());
        }
        String message = "Gemini HTTP " + status + errorSummary(response.body());
        // 429·408·5xx(503 과부하 포함)는 일시 오류, 401 은 키 문제라 전부 실패하므로 배치를 멈춘다.
        if (status == 429 || status == 408 || status >= 500) {
            throw new TagCallException(Kind.RETRYABLE, message);
        }
        if (status == 401 || (status == 403 && looksLikeKeyProblem(response.body()))) {
            throw new TagCallException(Kind.FATAL, message);
        }
        // 403 중 키 문제로 보이지 않는 것(예: "The caller does not have permission")은 비공개·접근 불가 영상일 수도,
        // 프로젝트·계정 단위 거부일 수도 있어 구분할 수 없다. 영상 상태는 바꾸지 않고 이번 배치에서만 건너뛰게 한다.
        if (status == 403) {
            throw new TagCallException(Kind.FORBIDDEN, message);
        }
        throw new TagCallException(Kind.PERMANENT, message);
    }

    /** 403 응답 본문이 키·프로젝트 단위 문제(키 무효·유출·API 비활성·결제)를 가리키는지. 영상 단위 거부와 구분한다. */
    private static boolean looksLikeKeyProblem(String body) {
        String text = body == null ? "" : body.toLowerCase(java.util.Locale.ROOT);
        return text.contains("api key") || text.contains("api_key") || text.contains("leaked")
                || text.contains("service_disabled") || text.contains("has not been used")
                || text.contains("billing") || text.contains("consumer_suspended");
    }

    private URI endpoint() {
        String base = props.gemini().baseUrl().replaceAll("/+$", "");
        return URI.create(base + "/models/" + props.model() + ":generateContent");
    }

    private String requestBody(TagRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("system_instruction", Map.of("parts", List.of(Map.of("text", systemPrompt.text()))));
        body.put("contents", List.of(Map.of(
                "role", "user",
                "parts", List.of(
                        Map.of("file_data", Map.of("file_uri", request.videoUrl())),
                        Map.of("text", request.toPromptText())))));
        body.put("generation_config", Map.of(
                "response_mime_type", "application/json",
                "response_schema", TaggingResponseSchema.build()));
        return mapper.writeValueAsString(body);
    }

    /** candidates[0] 의 text 파트를 이어 붙인다 (thought 파트 제외). 차단·빈 응답이면 빈 문자열을 돌려준다. */
    private String extractText(String responseBody) {
        JsonNode root;
        try {
            root = mapper.readTree(responseBody);
        } catch (JacksonException e) {
            return "";
        }
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        if (!parts.isArray()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts.values()) {
            if (part.path("thought").asBoolean(false)) continue;
            JsonNode text = part.get("text");
            if (text != null && text.isString()) sb.append(text.stringValue());
        }
        return sb.toString();
    }

    /** 오류 본문에서 status 와 message 앞부분만 뽑는다 (본문 전체를 로그에 남기지 않는다). */
    private String errorSummary(String body) {
        try {
            JsonNode error = mapper.readTree(body).path("error");
            String status = error.path("status").asString("");
            String message = error.path("message").asString("");
            if (message.length() > 120) message = message.substring(0, 120) + "…";
            return (status.isEmpty() ? "" : " " + status) + (message.isEmpty() ? "" : ": " + message);
        } catch (JacksonException | NullPointerException e) {
            return "";
        }
    }
}
