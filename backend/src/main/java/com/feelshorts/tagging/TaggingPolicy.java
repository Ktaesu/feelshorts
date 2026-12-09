package com.feelshorts.tagging;

import static com.feelshorts.tagging.TagVocabulary.*;

import com.feelshorts.tagging.TagResult.TopicTag;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 8-4 의 코드 규칙 중 파싱 뒤에 적용하는 것: 주제 제거(3번), 최종 확신도(1번), 승인 경로(2·4~7·9번, 6-4 표).
 * "승인 경로는 모델이 아니라 코드가 정한다" 때문에 모델이 낸 값은 여기서 입력으로만 쓴다. DB·네트워크를 쓰지 않는 순수 규칙이다.
 */
@Component
public class TaggingPolicy {

    /**
     * @param topics           확신도 0.5 이상인 주제만 (원래 순서)
     * @param topicConfidences 위 주제의 확신도
     * @param finalConfidence  min(role_confidence, 남은 주제 확신도들). 제외 영상은 role_confidence 가 있을 때만 값이 있다
     * @param reviewStatus     auto / pending / rejected
     */
    public record Decision(
            List<String> topics,
            Map<String, Double> topicConfidences,
            BigDecimal finalConfidence,
            String reviewStatus) {
    }

    private final TaggingProperties props;

    public TaggingPolicy(TaggingProperties props) {
        this.props = props;
    }

    /** @param excludeCandidate 제목·채널명 키워드 규칙에 걸렸는지 (8-4 10번) */
    public Decision decide(TagResult r, boolean excludeCandidate) {
        return decide(r, excludeCandidate, false);
    }

    /**
     * @param collectionNeedsReview 수집 단계에서 이미 검수 필요로 표시된 영상인지 (61~180초 길이 확인).
     *                              모델이 needs_review=false 라고 해도 검수 대기(pending)로 보낸다.
     */
    public Decision decide(TagResult r, boolean excludeCandidate, boolean collectionNeedsReview) {
        List<String> topics = new ArrayList<>();
        Map<String, Double> topicConfidences = new LinkedHashMap<>();
        BigDecimal finalConfidence = r.roleConfidence();
        for (TopicTag t : r.topics()) {
            if (t.confidence().compareTo(MIN_CONFIDENCE) < 0) {
                continue; // 3번: 0.5 미만 주제는 붙이지 않고 영상 전체 확신도 계산에서도 뺀다 (6-1)
            }
            topics.add(t.tag());
            topicConfidences.put(t.tag(), t.confidence().doubleValue());
            if (finalConfidence == null || t.confidence().compareTo(finalConfidence) < 0) {
                finalConfidence = t.confidence();
            }
        }
        return new Decision(List.copyOf(topics), Map.copyOf(topicConfidences), finalConfidence,
                reviewStatus(r, excludeCandidate, collectionNeedsReview, finalConfidence));
    }

    private String reviewStatus(TagResult r, boolean excludeCandidate, boolean collectionNeedsReview,
                               BigDecimal finalConfidence) {
        // 확신도와 무관하게 검수 대기로 보내는 경우 (6-4 표). 폐기(확신도 0.5 미만)보다 우선한다.
        //  - 제외 판정·제외 후보: 삭제하지 않고 검수 큐 "제외 후보" 탭에 올린다 (8-4 9·10번)
        //  - unsafe(피드에서만 제외, 5-1), needs_review(5-2), 광고성, 학습(7-6)
        //  - 일치율 80% 미만 format·음악 (1-3)
        boolean alwaysReview = r.exclude()
                || excludeCandidate
                || r.unsafe()
                || r.needsReview()
                || collectionNeedsReview
                || r.promotional()
                || ROLE_STUDY.equals(r.role())
                || props.reviewAlwaysFormats().contains(r.format());
        if (alwaysReview) {
            return STATUS_PENDING;
        }
        if (finalConfidence == null || finalConfidence.compareTo(MIN_CONFIDENCE) < 0) {
            return STATUS_REJECTED; // 폐기 대상 (6-4)
        }
        // auto 분기는 설정값으로 막아 둔다 (6-5: 정답지 85개 이상 재측정 뒤에 켠다). 꺼져 있으면 0.8 이상도 pending 이다.
        if (props.autoApproveEnabled() && finalConfidence.doubleValue() >= props.autoApproveThreshold()) {
            return STATUS_AUTO;
        }
        return STATUS_PENDING;
    }
}
