package com.feelshorts.tagging;

import java.math.BigDecimal;
import java.util.List;

/**
 * 8-3 응답을 파싱·검증한 결과 (확신도는 소수 둘째 자리로 반올림). 아직 8-4 의 코드 규칙(주제 제거, 최종 확신도, 승인 경로)을 적용하기 전이다.
 * exclude 이면 role, secondaryRole, flowStage 는 null 이고 topics 는 비어 있다.
 */
public record TagResult(
        boolean exclude,
        String excludeReason,
        String role,
        BigDecimal roleConfidence,
        String secondaryRole,
        List<TopicTag> topics,
        String flowStage,
        String format,
        List<String> keywords,
        boolean unsafe,
        List<Short> unsafeReasons,
        boolean needsReview,
        List<Short> needsReviewReasons,
        boolean promotional,
        List<String> evidence,
        String reason) {

    public record TopicTag(String tag, BigDecimal confidence) {
    }
}
