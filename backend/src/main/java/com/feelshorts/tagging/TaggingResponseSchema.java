package com.feelshorts.tagging;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 8-3 응답 형식을 Gemini 의 구조화 출력(response_schema)으로 옮긴 것. 시스템 프롬프트(8-2)에는 필드 이름이 없고
 * "지정된 JSON 형식"이라고만 쓰여 있어서, 이 스키마가 없으면 모델이 필드 이름을 추측한다(실제 호출에서 확인됨).
 *
 * 스키마는 모양만 강제한다. 값의 일관성(제외 시 role null, 주제 개수, 확신도 범위 등)은 {@link TagResponseParser} 가 검증한다.
 * Gemini 스키마는 OpenAPI 부분 집합이라 타입은 대문자, null 허용은 nullable 로 쓴다.
 */
final class TaggingResponseSchema {

    private TaggingResponseSchema() {
    }

    static Map<String, Object> build() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("exclude", type("BOOLEAN"));
        props.put("exclude_reason", nullable("STRING"));
        props.put("role", nullableEnum(TagVocabulary.ROLES));
        props.put("role_confidence", nullable("NUMBER"));
        props.put("secondary_role", nullableEnum(TagVocabulary.ROLES));
        Map<String, Object> topic = new LinkedHashMap<>();
        topic.put("tag", enumOf(TagVocabulary.TOPICS));
        topic.put("confidence", type("NUMBER"));
        props.put("topics", array(object(topic, List.of("tag", "confidence"))));
        props.put("flow_stage", nullableEnum(TagVocabulary.FLOW_STAGES));
        props.put("format", enumOf(TagVocabulary.FORMATS));
        props.put("keywords", array(type("STRING")));
        props.put("unsafe", type("BOOLEAN"));
        props.put("unsafe_reasons", array(type("INTEGER")));
        props.put("needs_review", type("BOOLEAN"));
        props.put("needs_review_reasons", array(type("INTEGER")));
        props.put("is_promotional", type("BOOLEAN"));
        props.put("evidence", array(type("STRING")));
        props.put("reason", type("STRING"));
        return object(props, List.copyOf(props.keySet()));
    }

    private static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "OBJECT");
        m.put("properties", properties);
        m.put("required", required);
        return m;
    }

    private static Map<String, Object> array(Map<String, Object> items) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "ARRAY");
        m.put("items", items);
        return m;
    }

    private static Map<String, Object> type(String type) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        return m;
    }

    private static Map<String, Object> nullable(String type) {
        Map<String, Object> m = type(type);
        m.put("nullable", true);
        return m;
    }

    private static Map<String, Object> enumOf(List<String> values) {
        Map<String, Object> m = type("STRING");
        m.put("enum", values);
        return m;
    }

    private static Map<String, Object> nullableEnum(List<String> values) {
        Map<String, Object> m = enumOf(values);
        m.put("nullable", true);
        return m;
    }
}
