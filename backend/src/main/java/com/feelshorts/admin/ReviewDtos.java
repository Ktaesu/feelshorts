package com.feelshorts.admin;

import com.feelshorts.video.Video;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 검수 API 의 요청·응답 모양. */
public final class ReviewDtos {

    private ReviewDtos() {
    }

    /**
     * 승인·거절 요청. edits 가 있으면 그 값 전체로 태그를 바꾼 뒤 처리한다 (화면이 현재 값을 모두 보낸다).
     *
     * @param status approved 또는 rejected
     */
    public record ReviewRequest(String status, Edits edits) {
    }

    /** 사람이 고친 태그. secondaryRole·flowStage 는 null 로 보내면 비운다. */
    public record Edits(
            String role,
            String secondaryRole,
            List<String> topics,
            String format,
            List<String> keywords,
            String flowStage) {
    }

    public record CsrfResponse(String token) {
    }

    public record Page(List<VideoView> items, long total, int page, int size) {
    }

    public record VideoView(
            Long id,
            String youtubeId,
            String title,
            String channel,
            Integer duration,
            String role,
            String secondaryRole,
            List<String> topics,
            Map<String, Double> topicConfidences,
            String format,
            List<String> keywords,
            String flowStage,
            Double roleConfidence,
            Double confidence,
            List<String> evidence,
            String tagReason,
            boolean unsafe,
            List<Short> unsafeReasons,
            boolean needsReview,
            List<Short> needsReviewReasons,
            boolean promotional,
            boolean excluded,
            String excludeReason,
            boolean excludeCandidate,
            String reviewStatus,
            boolean edited,
            Instant taggedAt) {

        static VideoView of(Video v) {
            return new VideoView(
                    v.getId(), v.getYoutubeId(), v.getTitle(), v.getChannel(), v.getDuration(),
                    v.getRole(), v.getSecondaryRole(), v.getTopics(), v.getTopicConfidences(),
                    v.getFormat(), v.getKeywords(), v.getFlowStage(),
                    v.getRoleConfidence() == null ? null : v.getRoleConfidence().doubleValue(),
                    v.getConfidence() == null ? null : v.getConfidence().doubleValue(),
                    v.getEvidence(), v.getTagReason(),
                    v.isUnsafe(), v.getUnsafeReasons(), v.isNeedsReview(), v.getNeedsReviewReasons(),
                    v.isPromotional(), v.isExcluded(), v.getExcludeReason(), v.isExcludeCandidate(),
                    v.getReviewStatus(), v.getTagOriginal() != null, v.getTaggedAt());
        }
    }
}
