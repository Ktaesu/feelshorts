package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 8-3 파싱과 8-4 8번(허용 목록·규칙 위반 응답은 버린다) 검증. */
class TagResponseParserTest {

    private final TagResponseParser parser = new TagResponseParser();

    @Test
    void parsesTheSampleResponse() throws Exception {
        TagResult r = parser.parse(TagResponses.validJson());
        assertThat(r.exclude()).isFalse();
        assertThat(r.role()).isEqualTo("위로");
        assertThat(r.roleConfidence()).isEqualByComparingTo("0.82");
        assertThat(r.topics()).containsExactly(new TagResult.TopicTag("번아웃", new BigDecimal("0.85")));
        assertThat(r.format()).isEqualTo("기타");
        assertThat(r.flowStage()).isNull();
        assertThat(r.evidence()).hasSize(1);
    }

    @Test
    void stripsMarkdownCodeFence() throws Exception {
        String fenced = "```json\n" + TagResponses.validJson() + "\n```";
        assertThat(parser.parse(fenced).role()).isEqualTo("위로");
    }

    @Test
    void roundsConfidenceToTwoDecimalsForNumeric32Column() throws Exception {
        Map<String, Object> m = TagResponses.valid();
        m.put("role_confidence", 0.825);
        assertThat(parser.parse(TagResponses.json(m)).roleConfidence()).isEqualByComparingTo("0.83");
    }

    @Test
    void trimsEvidenceToFiveInsteadOfRejecting() throws Exception {
        Map<String, Object> m = TagResponses.valid();
        m.put("evidence", List.of("1", "2", "3", "4", "5", "6", "7"));
        assertThat(parser.parse(TagResponses.json(m)).evidence()).hasSize(5);
    }

    @Test
    void excludedResponseKeepsInterestKeywords() throws Exception {
        TagResult r = parser.parse(TagResponses.json(TagResponses.excluded()));
        assertThat(r.exclude()).isTrue();
        assertThat(r.role()).isNull();
        assertThat(r.keywords()).containsExactly("롤");
    }

    @Test
    void studyRoleWithStudyTopicAtBoundaryAndFocusStageIsValid() throws Exception {
        Map<String, Object> m = TagResponses.valid();
        m.put("role", "학습");
        m.put("topics", List.of(TagResponses.topic("공부", 0.5)));
        m.put("flow_stage", "집중");
        m.put("keywords", List.of("정처기"));
        assertThat(parser.parse(TagResponses.json(m)).role()).isEqualTo("학습");
    }

    @Test
    void motivationWithStudyTopicMayHaveAnyFlowStage() throws Exception {
        Map<String, Object> m = TagResponses.valid();
        m.put("role", "동기부여");
        m.put("topics", List.of(TagResponses.topic("공부", 0.9)));
        m.put("flow_stage", "시작");
        assertThat(parser.parse(TagResponses.json(m)).flowStage()).isEqualTo("시작");
    }

    static Stream<Arguments> violations() {
        return Stream.of(
                bad("role 이 허용 목록 밖", m -> m.put("role", "슬픔")),
                bad("옛 역할 공감", m -> m.put("role", "공감")),
                bad("secondary_role 에 주제 값(가족)", m -> m.put("secondary_role", "가족")),
                bad("secondary_role 이 임의 값", m -> m.put("secondary_role", "휴식")),
                bad("secondary_role == role", m -> m.put("secondary_role", "위로")),
                bad("format 이 허용 목록 밖(사연)", m -> m.put("format", "사연")),
                bad("format 없음", m -> m.remove("format")),
                bad("topics 태그가 허용 목록 밖", m -> m.put("topics", List.of(TagResponses.topic("연애", 0.9)))),
                bad("topics 중복", m -> m.put("topics",
                        List.of(TagResponses.topic("관계", 0.9), TagResponses.topic("관계", 0.8)))),
                bad("topics 4개", m -> m.put("topics", List.of(
                        TagResponses.topic("공부", 0.9), TagResponses.topic("관계", 0.9),
                        TagResponses.topic("가족", 0.9), TagResponses.topic("번아웃", 0.9)))),
                bad("확신도 범위 초과", m -> m.put("role_confidence", 1.2)),
                bad("확신도가 문자열", m -> m.put("role_confidence", "높음")),
                bad("주제 확신도 음수", m -> m.put("topics", List.of(TagResponses.topic("번아웃", -0.1)))),
                bad("flow_stage 가 허용 목록 밖", m -> m.put("flow_stage", "회복")),
                bad("공부 주제 없는데 flow_stage 가 있음", m -> {
                    m.put("role", "동기부여");
                    m.put("flow_stage", "시작");
                }),
                bad("공부가 0.5 미만이라 빠지는데 flow_stage 가 있음", m -> {
                    m.put("role", "동기부여");
                    m.put("topics", List.of(TagResponses.topic("공부", 0.49)));
                    m.put("flow_stage", "시작");
                }),
                bad("눈물인데 flow_stage 가 있음(공부 주제여도 null)", m -> {
                    m.put("role", "눈물");
                    m.put("topics", List.of(TagResponses.topic("공부", 0.9)));
                    m.put("flow_stage", "시작");
                }),
                bad("학습인데 공부 주제 없음", m -> {
                    m.put("role", "학습");
                    m.put("flow_stage", "집중");
                }),
                bad("학습인데 flow_stage 가 집중이 아님", m -> {
                    m.put("role", "학습");
                    m.put("topics", List.of(TagResponses.topic("공부", 0.9)));
                    m.put("flow_stage", "시작");
                }),
                bad("학습인데 flow_stage 가 없음", m -> {
                    m.put("role", "학습");
                    m.put("topics", List.of(TagResponses.topic("공부", 0.9)));
                }),
                bad("exclude 인데 role 이 있음", m -> {
                    m.put("exclude", true);
                    m.put("topics", new ArrayList<>());
                }),
                bad("exclude 인데 topics 가 있음", m -> {
                    m.put("exclude", true);
                    m.put("role", null);
                    m.put("role_confidence", null);
                }),
                bad("exclude 아닌데 role 이 null", m -> m.put("role", null)),
                bad("exclude 아닌데 role_confidence 가 null", m -> m.put("role_confidence", null)),
                bad("keywords 4개", m -> m.put("keywords", List.of("a", "b", "c", "d"))),
                bad("keywords 에 빈 문자열", m -> m.put("keywords", List.of(" "))),
                bad("unsafe=false 인데 사유가 있음", m -> m.put("unsafe_reasons", List.of(4))),
                bad("unsafe 사유 번호가 범위 밖", m -> {
                    m.put("unsafe", true);
                    m.put("unsafe_reasons", List.of(6));
                }),
                bad("needs_review=false 인데 사유가 있음", m -> m.put("needs_review_reasons", List.of(1))),
                bad("needs_review 사유 번호가 범위 밖(3)", m -> {
                    m.put("needs_review", true);
                    m.put("needs_review_reasons", List.of(3));
                }),
                bad("unsafe 가 true/false 가 아님", m -> m.put("unsafe", "false")),
                bad("필수 불리언 누락(exclude)", m -> m.remove("exclude")),
                bad("필수 불리언 누락(is_promotional)", m -> m.remove("is_promotional")));
    }

    private static Arguments bad(String name, Consumer<Map<String, Object>> mutation) {
        return Arguments.of(name, mutation);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("violations")
    void rejectsRuleViolations(String name, Consumer<Map<String, Object>> mutation) {
        Map<String, Object> m = TagResponses.valid();
        mutation.accept(m);
        assertThatThrownBy(() -> parser.parse(TagResponses.json(m)))
                .isInstanceOf(InvalidTagResponseException.class);
    }

    @ParameterizedTest(name = "[{0}]")
    @MethodSource("notJson")
    void rejectsUnparseableResponses(String raw) {
        assertThatThrownBy(() -> parser.parse(raw)).isInstanceOf(InvalidTagResponseException.class);
    }

    static Stream<String> notJson() {
        return Stream.of("", "   ", "죄송합니다. 분류할 수 없습니다.", "{\"exclude\": ", "[]", "\"위로\"");
    }

    @Test
    void collectsAllViolationsInOneException() {
        Map<String, Object> m = TagResponses.valid();
        m.put("role", "슬픔");
        m.put("format", "사연");
        m.put("keywords", new ArrayList<>(List.of("a", "b", "c", "d")));
        assertThatThrownBy(() -> parser.parse(TagResponses.json(m)))
                .isInstanceOfSatisfying(InvalidTagResponseException.class,
                        e -> assertThat(e.violations()).hasSizeGreaterThanOrEqualTo(3));
    }
}
