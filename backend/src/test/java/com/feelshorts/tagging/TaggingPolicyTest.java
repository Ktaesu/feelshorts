package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.tagging.TagResult.TopicTag;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** 8-4 의 코드 규칙(주제 제거, 최종 확신도, 승인 경로)을 표로 검증한다. 경계: 확신도 0.5 / 0.8. */
class TaggingPolicyTest {

    /** 기본: 눈물 0.90, 주제 없음, 형식 기타, 스위치 전부 꺼짐. */
    static class R {
        boolean exclude;
        String role = "눈물";
        String roleConf = "0.90";
        List<TopicTag> topics = List.of();
        String format = "기타";
        boolean unsafe, needsReview, promotional;

        R role(String role, String conf) { this.role = role; this.roleConf = conf; return this; }
        R topics(TopicTag... t) { this.topics = List.of(t); return this; }
        R format(String f) { this.format = f; return this; }
        R unsafe() { this.unsafe = true; return this; }
        R needsReview() { this.needsReview = true; return this; }
        R promotional() { this.promotional = true; return this; }
        R excluded(String conf) {
            this.exclude = true;
            this.role = null;
            this.roleConf = conf;
            this.topics = List.of();
            return this;
        }

        TagResult build() {
            return new TagResult(exclude, exclude ? "제외 사유" : null, role,
                    roleConf == null ? null : new BigDecimal(roleConf), null, topics, null, format, List.of(),
                    unsafe, unsafe ? List.of((short) 4) : List.of(),
                    needsReview, needsReview ? List.of((short) 1) : List.of(), promotional, List.of("근거"), "이유");
        }
    }

    static TopicTag t(String tag, String conf) {
        return new TopicTag(tag, new BigDecimal(conf));
    }

    record Case(String name, UnaryOperator<R> input, boolean excludeCandidate, boolean auto,
            String expectedStatus, String expectedFinal, List<String> expectedTopics) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Case c(String name, UnaryOperator<R> in, boolean cand, boolean auto, String status, String fin,
            String... topics) {
        return new Case(name, in, cand, auto, status, fin, List.of(topics));
    }

    static Stream<Case> table() {
        return Stream.of(
                // --- 확신도 경계 (자동 승인 꺼짐: 0.8 이상도 pending) ---
                c("0.80 자동 승인 꺼짐 -> pending", r -> r.role("눈물", "0.80"), false, false, "pending", "0.80"),
                c("0.95 자동 승인 꺼짐 -> pending", r -> r.role("눈물", "0.95"), false, false, "pending", "0.95"),
                c("0.50 -> pending (폐기 아님)", r -> r.role("눈물", "0.50"), false, false, "pending", "0.50"),
                c("0.49 -> rejected (폐기)", r -> r.role("눈물", "0.49"), false, false, "rejected", "0.49"),
                c("0.00 -> rejected", r -> r.role("눈물", "0.00"), false, false, "rejected", "0.00"),
                // --- auto 분기 (설정으로만 켜짐) ---
                c("자동 승인 켬, 0.80 -> auto", r -> r.role("힐링", "0.80"), false, true, "auto", "0.80"),
                c("자동 승인 켬, 0.79 -> pending", r -> r.role("힐링", "0.79"), false, true, "pending", "0.79"),
                c("자동 승인 켬, 0.49 -> rejected", r -> r.role("힐링", "0.49"), false, true, "rejected", "0.49"),
                // --- 항상 pending: 확신도와 무관 (자동 승인을 켜도) ---
                c("unsafe 0.95 -> pending", r -> r.role("위로", "0.95").unsafe(), false, true, "pending", "0.95"),
                c("unsafe 0.30 -> pending (자동 폐기 안 함)", r -> r.role("위로", "0.30").unsafe(), false, false,
                        "pending", "0.30"),
                c("needs_review 0.95 -> pending", r -> r.role("눈물", "0.95").needsReview(), false, true, "pending",
                        "0.95"),
                c("needs_review 0.30 -> pending", r -> r.role("눈물", "0.30").needsReview(), false, false, "pending",
                        "0.30"),
                c("unsafe + needs_review 동시 0.95 -> pending", r -> r.role("눈물", "0.95").unsafe().needsReview(),
                        false, true, "pending", "0.95"),
                c("unsafe + needs_review 동시 0.20 -> pending", r -> r.role("눈물", "0.20").unsafe().needsReview(),
                        false, false, "pending", "0.20"),
                c("광고성 0.95 -> pending", r -> r.role("위로", "0.95").promotional(), false, true, "pending", "0.95"),
                c("역할 학습 0.95 -> pending", r -> r.role("학습", "0.95").topics(t("공부", "0.95")), false, true,
                        "pending", "0.95", "공부"),
                c("역할 학습 0.30 -> pending", r -> r.role("학습", "0.30").topics(t("공부", "0.90")), false, false,
                        "pending", "0.30", "공부"),
                c("형식 음악 0.95 -> pending", r -> r.role("힐링", "0.95").format("음악"), false, true, "pending",
                        "0.95"),
                c("형식 음악 0.30 -> pending", r -> r.role("힐링", "0.30").format("음악"), false, false, "pending",
                        "0.30"),
                c("형식 동물 0.95 자동 승인 켬 -> auto (음악이 아니면 풀림)", r -> r.role("힐링", "0.95").format("동물"), false,
                        true, "auto", "0.95"),
                // --- 제외 판정과 제외 후보: 삭제하지 않고 pending ---
                c("제외 판정 (role null, 확신도 없음) -> pending", r -> r.excluded(null), false, true, "pending", null),
                c("제외 판정 확신도 0.30 -> pending (폐기 아님)", r -> r.excluded("0.30"), false, false, "pending", "0.30"),
                c("제외 판정 확신도 0.95 자동 승인 켬 -> pending", r -> r.excluded("0.95"), false, true, "pending", "0.95"),
                c("제외 후보 0.30 -> pending (폐기 규칙과 별개)", r -> r.role("웃음", "0.30"), true, false, "pending", "0.30"),
                c("제외 후보 0.95 자동 승인 켬 -> pending", r -> r.role("웃음", "0.95"), true, true, "pending", "0.95"),
                // --- 주제 0.5 미만 제거와 최종 확신도 = min ---
                c("주제 0.49 는 제거, 확신도 계산에서도 뺌", r -> r.role("위로", "0.90").topics(t("번아웃", "0.49")), false,
                        true, "auto", "0.90"),
                c("주제 0.50 은 유지 -> 최종 0.50", r -> r.role("위로", "0.90").topics(t("번아웃", "0.50")), false, false,
                        "pending", "0.50", "번아웃"),
                c("주제 0.60 이 역할 0.90 보다 낮음 -> 최종 0.60", r -> r.role("위로", "0.90").topics(t("번아웃", "0.60")),
                        false, true, "pending", "0.60", "번아웃"),
                c("역할 0.70 이 주제 0.90 보다 낮음 -> 최종 0.70", r -> r.role("위로", "0.70").topics(t("가족", "0.90")),
                        false, false, "pending", "0.70", "가족"),
                c("주제 여러 개 중 일부만 제거 -> 남은 것의 min", r -> r.role("눈물", "0.95")
                        .topics(t("가족", "0.80"), t("관계", "0.40"), t("번아웃", "0.65")), false, false, "pending",
                        "0.65", "가족", "번아웃"),
                c("역할 0.45 + 주제 0.40(제거) -> 최종 0.45, 폐기", r -> r.role("위로", "0.45").topics(t("번아웃", "0.40")),
                        false, false, "rejected", "0.45"),
                c("역할 0.90 + 주제 0.80 경계, 자동 승인 켬 -> auto", r -> r.role("위로", "0.90").topics(t("번아웃", "0.80")),
                        false, true, "auto", "0.80", "번아웃"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    void decides(Case c) {
        TaggingPolicy policy = new TaggingPolicy(TagResponses.props(c.auto()));
        TaggingPolicy.Decision d = policy.decide(c.input().apply(new R()).build(), c.excludeCandidate());

        assertThat(d.reviewStatus()).isEqualTo(c.expectedStatus());
        if (c.expectedFinal() == null) {
            assertThat(d.finalConfidence()).isNull();
        } else {
            assertThat(d.finalConfidence()).isEqualByComparingTo(c.expectedFinal());
        }
        assertThat(d.topics()).containsExactlyElementsOf(c.expectedTopics());
        assertThat(d.topicConfidences().keySet()).containsExactlyInAnyOrderElementsOf(c.expectedTopics());
    }

    @Test
    void reviewAlwaysFormatsIsConfigurable() {
        TagResult r = new R().role("위로", "0.90").format("강연·토크").build();
        assertThat(new TaggingPolicy(TagResponses.props(true, List.of("음악"))).decide(r, false).reviewStatus())
                .isEqualTo("auto");
        assertThat(new TaggingPolicy(TagResponses.props(true, List.of("음악", "강연·토크"))).decide(r, false).reviewStatus())
                .isEqualTo("pending");
    }

    @Test
    void autoNeverHappensWhenAutoApproveIsOff() {
        TaggingPolicy policy = new TaggingPolicy(TagResponses.props(false));
        for (String conf : List.of("0.50", "0.80", "0.90", "1.00")) {
            for (String role : List.of("눈물", "위로", "힐링", "웃음", "동기부여")) {
                assertThat(policy.decide(new R().role(role, conf).build(), false).reviewStatus())
                        .as("%s %s", role, conf).isNotEqualTo("auto");
            }
        }
    }

    @Test
    void doesNotChangeTheInputFlags() {
        // unsafe 는 승인 경로와 무관하게 그대로 유지되어야 피드에서 제외된다 (5-1). 정책은 상태만 정하고 플래그를 건드리지 않는다.
        TagResult r = new R().role("위로", "0.95").unsafe().needsReview().build();
        TaggingPolicy.Decision d = new TaggingPolicy(TagResponses.props(true)).decide(r, false);
        assertThat(d.reviewStatus()).isEqualTo("pending");
        assertThat(r.unsafe()).isTrue();
        assertThat(r.needsReview()).isTrue();
    }
}
