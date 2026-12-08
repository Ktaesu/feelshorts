package com.feelshorts.tagging;

import static com.feelshorts.tagging.TagVocabulary.*;

import com.feelshorts.tagging.TagResult.TopicTag;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini 응답(8-3 JSON)을 파싱하고 응답 자체의 규칙 위반을 검사한다 (8-4 8번).
 * 위반은 첫 번째에서 멈추지 않고 모아서 {@link InvalidTagResponseException} 하나로 던진다.
 * 확신도 계산·승인 경로 같은 8-4 의 나머지 규칙은 {@link TaggingPolicy} 가 한다.
 */
@Component
public class TagResponseParser {

    private final JsonMapper mapper = JsonMapper.builder().build();

    public TagResult parse(String raw) throws InvalidTagResponseException {
        String json = stripCodeFence(raw);
        if (json.isBlank()) {
            throw new InvalidTagResponseException(List.of("빈 응답"));
        }
        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JacksonException e) {
            throw new InvalidTagResponseException(List.of("JSON 파싱 실패"));
        }
        if (root == null || !root.isObject()) {
            throw new InvalidTagResponseException(List.of("최상위가 JSON 객체가 아님"));
        }

        List<String> v = new ArrayList<>();
        boolean exclude = requiredBoolean(root, "exclude", v);
        String excludeReason = optionalString(root, "exclude_reason", v);
        String role = optionalEnum(root, "role", ROLES, v);
        BigDecimal roleConfidence = optionalConfidence(root, "role_confidence", v);
        String secondaryRole = optionalEnum(root, "secondary_role", ROLES, v);
        List<TopicTag> topics = topics(root, v);
        String flowStage = optionalEnum(root, "flow_stage", FLOW_STAGES, v);
        String format = optionalEnum(root, "format", FORMATS, v);
        List<String> keywords = stringList(root, "keywords", v);
        boolean unsafe = requiredBoolean(root, "unsafe", v);
        List<Short> unsafeReasons = reasonList(root, "unsafe_reasons", UNSAFE_REASON_MAX, v);
        boolean needsReview = requiredBoolean(root, "needs_review", v);
        List<Short> needsReviewReasons = reasonList(root, "needs_review_reasons", NEEDS_REVIEW_REASON_MAX, v);
        boolean promotional = requiredBoolean(root, "is_promotional", v);
        List<String> evidence = stringList(root, "evidence", v);
        String reason = optionalString(root, "reason", v);

        if (format == null) {
            v.add("format: 필수 값이 없음");
        }
        if (exclude) {
            // 8-3: exclude 이면 role·secondary_role 은 null, topics 는 빈 배열, flow_stage 는 null (keywords 는 채운다)
            if (role != null) v.add("exclude=true 인데 role 이 있음");
            if (secondaryRole != null) v.add("exclude=true 인데 secondary_role 이 있음");
            if (!topics.isEmpty()) v.add("exclude=true 인데 topics 가 비어 있지 않음");
            if (flowStage != null) v.add("exclude=true 인데 flow_stage 가 있음");
        } else {
            if (role == null) v.add("role: exclude=false 인데 값이 없음");
            if (roleConfidence == null) v.add("role_confidence: exclude=false 인데 값이 없음");
        }
        if (secondaryRole != null && secondaryRole.equals(role)) {
            v.add("secondary_role 이 role 과 같음");
        }
        if (keywords.size() > MAX_KEYWORDS) {
            v.add("keywords 가 " + MAX_KEYWORDS + "개 초과");
        }
        if (!unsafe && !unsafeReasons.isEmpty()) {
            v.add("unsafe=false 인데 unsafe_reasons 가 비어 있지 않음");
        }
        if (!needsReview && !needsReviewReasons.isEmpty()) {
            v.add("needs_review=false 인데 needs_review_reasons 가 비어 있지 않음");
        }

        // flow_stage·학습 규칙은 확신도 0.5 미만 주제를 뺀 뒤의 topics 로 판단한다 (6-1, 8-4 3번)
        boolean studyAttached = topics.stream()
                .anyMatch(t -> TOPIC_STUDY.equals(t.tag()) && t.confidence().compareTo(MIN_CONFIDENCE) >= 0);
        if (flowStage != null) {
            if (!studyAttached) {
                v.add("공부 관련이 아닌데 flow_stage 에 값이 있음");
            }
            if (role != null && !ROLE_MOTIVATION.equals(role) && !ROLE_STUDY.equals(role)) {
                v.add("flow_stage 는 동기부여·학습에만 쓸 수 있음 (role=" + role + ")");
            }
        }
        if (ROLE_STUDY.equals(role)) {
            if (!studyAttached) v.add("role=학습 인데 topics 에 공부가 없음");
            if (!STAGE_FOCUS.equals(flowStage)) v.add("role=학습 인데 flow_stage 가 집중이 아님");
        }

        if (!v.isEmpty()) {
            throw new InvalidTagResponseException(v);
        }
        // 근거는 DB 제약(최대 5개)을 넘으면 앞 5개만 쓴다. 규칙 위반으로 보지 않는다.
        List<String> trimmedEvidence = evidence.size() > MAX_EVIDENCE ? evidence.subList(0, MAX_EVIDENCE) : evidence;
        return new TagResult(exclude, excludeReason, role, roleConfidence, secondaryRole, topics, flowStage, format,
                keywords, unsafe, unsafeReasons, needsReview, needsReviewReasons, promotional,
                List.copyOf(trimmedEvidence), reason);
    }

    /** 모델이 ```json 울타리로 감싸 보내는 경우를 벗긴다. */
    private static String stripCodeFence(String raw) {
        if (raw == null) return "";
        String s = raw.strip();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            s = firstNewline < 0 ? "" : s.substring(firstNewline + 1);
            if (s.stripTrailing().endsWith("```")) {
                s = s.stripTrailing();
                s = s.substring(0, s.length() - 3);
            }
        }
        return s.strip();
    }

    private static boolean requiredBoolean(JsonNode root, String field, List<String> v) {
        JsonNode n = root.get(field);
        if (n == null || !n.isBoolean()) {
            v.add(field + ": true/false 가 필요함");
            return false;
        }
        return n.booleanValue();
    }

    private static String optionalString(JsonNode root, String field, List<String> v) {
        JsonNode n = root.get(field);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) {
            v.add(field + ": 문자열이 아님");
            return null;
        }
        return n.stringValue();
    }

    private static String optionalEnum(JsonNode root, String field, List<String> allowed, List<String> v) {
        String s = optionalString(root, field, v);
        if (s != null && !allowed.contains(s)) {
            v.add(field + ": 허용 목록 밖의 값 '" + abbreviate(s) + "'");
            return null;
        }
        return s;
    }

    private static BigDecimal optionalConfidence(JsonNode root, String field, List<String> v) {
        JsonNode n = root.get(field);
        if (n == null || n.isNull()) return null;
        if (!n.isNumber()) {
            v.add(field + ": 숫자가 아님");
            return null;
        }
        return confidence(n, field, v);
    }

    private static BigDecimal confidence(JsonNode n, String field, List<String> v) {
        BigDecimal d = n.decimalValue();
        if (d.compareTo(BigDecimal.ZERO) < 0 || d.compareTo(BigDecimal.ONE) > 0) {
            v.add(field + ": 0~1 범위 밖");
            return null;
        }
        return d.setScale(2, RoundingMode.HALF_UP); // DB 컬럼이 NUMERIC(3,2)
    }

    private static List<TopicTag> topics(JsonNode root, List<String> v) {
        JsonNode n = root.get("topics");
        if (n == null || n.isNull()) return List.of();
        if (!n.isArray()) {
            v.add("topics: 배열이 아님");
            return List.of();
        }
        List<TopicTag> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode item : n.values()) {
            JsonNode tagNode = item.get("tag");
            JsonNode confNode = item.get("confidence");
            if (tagNode == null || !tagNode.isString() || !TOPICS.contains(tagNode.stringValue())) {
                v.add("topics[].tag: 허용 목록 밖의 값");
                continue;
            }
            String tag = tagNode.stringValue();
            if (confNode == null || !confNode.isNumber()) {
                v.add("topics[" + tag + "].confidence: 숫자가 필요함");
                continue;
            }
            BigDecimal conf = confidence(confNode, "topics[" + tag + "].confidence", v);
            if (!seen.add(tag)) {
                v.add("topics: '" + tag + "' 중복");
                continue;
            }
            if (conf != null) out.add(new TopicTag(tag, conf));
        }
        if (n.size() > MAX_TOPICS) {
            v.add("topics 가 " + MAX_TOPICS + "개 초과");
        }
        return out;
    }

    private static List<String> stringList(JsonNode root, String field, List<String> v) {
        JsonNode n = root.get(field);
        if (n == null || n.isNull()) return List.of();
        if (!n.isArray()) {
            v.add(field + ": 배열이 아님");
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : n.values()) {
            if (!item.isString() || item.stringValue().isBlank()) {
                v.add(field + ": 비어 있지 않은 문자열이어야 함");
                continue;
            }
            out.add(item.stringValue().strip());
        }
        return out;
    }

    private static List<Short> reasonList(JsonNode root, String field, int max, List<String> v) {
        JsonNode n = root.get(field);
        if (n == null || n.isNull()) return List.of();
        if (!n.isArray()) {
            v.add(field + ": 배열이 아님");
            return List.of();
        }
        List<Short> out = new ArrayList<>();
        for (JsonNode item : n.values()) {
            if (!item.isIntegralNumber() || item.intValue() < 1 || item.intValue() > max) {
                v.add(field + ": 1~" + max + " 번호여야 함");
                continue;
            }
            Short code = (short) item.intValue();
            if (!out.contains(code)) out.add(code);
        }
        return out;
    }

    private static String abbreviate(String s) {
        return s.length() <= 20 ? s : s.substring(0, 20) + "…";
    }
}
