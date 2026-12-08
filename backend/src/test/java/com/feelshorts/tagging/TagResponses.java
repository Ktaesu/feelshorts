package com.feelshorts.tagging;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** 테스트용 8-3 응답 JSON 만들기. 기본값은 8-3 의 예시(위로, 번아웃 0.85)이다. 가짜 데이터만 쓴다. */
final class TagResponses {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private TagResponses() {
    }

    static Map<String, Object> valid() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("exclude", false);
        m.put("exclude_reason", null);
        m.put("role", "위로");
        m.put("role_confidence", 0.82);
        m.put("secondary_role", null);
        m.put("topics", new ArrayList<>(List.of(topic("번아웃", 0.85))));
        m.put("flow_stage", null);
        m.put("format", "기타");
        m.put("keywords", new ArrayList<>());
        m.put("unsafe", false);
        m.put("unsafe_reasons", new ArrayList<>());
        m.put("needs_review", false);
        m.put("needs_review_reasons", new ArrayList<>());
        m.put("is_promotional", false);
        m.put("evidence", new ArrayList<>(List.of("제목: \"번아웃은 게으름이 아니에요\"")));
        m.put("reason", "자책을 풀어 주고 쉬어도 된다고 말하는 영상.");
        return m;
    }

    static Map<String, Object> topic(String tag, double confidence) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("tag", tag);
        t.put("confidence", confidence);
        return t;
    }

    static String json(Map<String, Object> m) {
        return MAPPER.writeValueAsString(m);
    }

    static String validJson() {
        return json(valid());
    }

    /** 제외 판정 응답: role·topics·flow_stage 는 비우고 keywords 에 관심사를 채운다. */
    static Map<String, Object> excluded() {
        Map<String, Object> m = valid();
        m.put("exclude", true);
        m.put("exclude_reason", "게임 클립은 일관되게 제외");
        m.put("role", null);
        m.put("role_confidence", null);
        m.put("topics", new ArrayList<>());
        m.put("keywords", new ArrayList<>(List.of("롤")));
        return m;
    }

    /** 실제 대기 없이 호출 간격만 기록하는 Sleeper. */
    static final class RecordingSleeper implements Sleeper {
        final List<Duration> slept = new ArrayList<>();

        @Override
        public void sleep(Duration duration) {
            slept.add(duration);
        }
    }

    /** 테스트용 설정. @DefaultValue 는 생성자 직접 호출에서는 적용되지 않으므로 여기서 같은 기본값을 채운다. */
    static TaggingProperties props(boolean autoApprove) {
        return props(autoApprove, List.of("음악"));
    }

    static TaggingProperties props(boolean autoApprove, List<String> reviewAlwaysFormats) {
        return new TaggingProperties(
                false, 20, "test-model", autoApprove, 0.8, reviewAlwaysFormats,
                new TaggingProperties.Schedule(Duration.ofMinutes(30), Duration.ofMinutes(1)),
                new TaggingProperties.Retry(5, List.of(
                        Duration.ofSeconds(5), Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60))),
                new TaggingProperties.Gemini("test-key-not-real", "http://localhost:0/v1beta",
                        Duration.ofSeconds(2), Duration.ofSeconds(5)),
                new TaggingProperties.ExcludeKeywords(List.of("롤", "LCK"), List.of("직캠", "비하인드"), List.of("국회")),
                new TaggingProperties.Queue(5, 500, 3));
    }
}
