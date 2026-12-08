package com.feelshorts.tagging;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 태깅 배치 설정 (feelshorts.tagging.*). 기본값은 application.yml 이 아니라 여기에 둬서 설정이 없어도 안전하게 꺼진 상태로 뜬다.
 *
 * @param enabled              true 일 때만 @Scheduled 배치가 돈다. 기본 꺼짐.
 * @param batchSize            한 번 실행에 처리할 영상 수 상한
 * @param model                Gemini 모델 이름 (설정값, 바꿔서 쓸 수 있게)
 * @param autoApproveEnabled   8-4 의 auto 분기. false 인 동안은 어떤 영상도 auto 가 되지 않는다 (6-4, 6-5)
 * @param autoApproveThreshold autoApproveEnabled=true 일 때 auto 가 되는 최종 확신도 하한 (6-5: 재개할 때 다시 정함)
 * @param reviewAlwaysFormats  일치율 80% 미만이라 항상 검수 대기로 보내는 format (1-3, 6-4). 초기값은 음악
 */
@ConfigurationProperties("feelshorts.tagging")
public record TaggingProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("20") int batchSize,
        @DefaultValue("gemini-3.5-flash-lite") String model,
        @DefaultValue("false") boolean autoApproveEnabled,
        @DefaultValue("0.8") double autoApproveThreshold,
        @DefaultValue("음악") List<String> reviewAlwaysFormats,
        @DefaultValue Schedule schedule,
        @DefaultValue Retry retry,
        @DefaultValue Gemini gemini,
        @DefaultValue ExcludeKeywords excludeKeywords) {

    /** 배치 주기. 이전 실행이 끝난 뒤부터 센다 (fixed delay). */
    public record Schedule(
            @DefaultValue("PT30M") Duration fixedDelay,
            @DefaultValue("PT1M") Duration initialDelay) {
    }

    /** 호출 재시도: maxAttempts 번 시도하고, 실패할 때마다 backoff 만큼 기다린다 (기본 5회, 사이사이 5·15·30·60초). */
    public record Retry(
            @DefaultValue("5") int maxAttempts,
            @DefaultValue({"5s", "15s", "30s", "60s"}) List<Duration> backoff) {
    }

    /** apiKey 는 환경변수 GEMINI_API_KEY 에서 온다. toString 에 찍히지 않게 가린다. */
    public record Gemini(
            String apiKey,
            @DefaultValue("https://generativelanguage.googleapis.com/v1beta") String baseUrl,
            @DefaultValue("PT10S") Duration connectTimeout,
            @DefaultValue("PT2M") Duration requestTimeout) {

        public boolean hasApiKey() {
            return apiKey != null && !apiKey.isBlank();
        }

        @Override
        public String toString() {
            return "Gemini[apiKey=" + (hasApiKey() ? "***" : "(unset)") + ", baseUrl=" + baseUrl + "]";
        }
    }

    /** 8-4 10번 제외 후보 키워드. 코드 수정 없이 설정으로 바꾼다 (목록은 application.yml 의 초기값). */
    public record ExcludeKeywords(
            @DefaultValue List<String> game,
            @DefaultValue List<String> fandom,
            @DefaultValue List<String> politics) {

        public List<String> all() {
            return java.util.stream.Stream.of(game, fandom, politics)
                    .flatMap(List::stream)
                    .toList();
        }
    }
}
