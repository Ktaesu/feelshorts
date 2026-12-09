package com.feelshorts.admin;

import com.feelshorts.admin.ReviewDtos.Edits;
import com.feelshorts.admin.ReviewDtos.Page;
import com.feelshorts.admin.ReviewDtos.VideoView;
import com.feelshorts.tagging.TagVocabulary;
import com.feelshorts.video.ReviewTab;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** 검수 큐 조회와 승인·거절·태그 수정. 허용 값은 {@link TagVocabulary}(= DB CHECK 제약)를 따른다. */
@Service
public class ReviewService {

    static final int MAX_PAGE_SIZE = 100;
    static final String APPROVED = "approved";
    static final String REJECTED = "rejected";

    private final VideoRepository videos;

    public ReviewService(VideoRepository videos) {
        this.videos = videos;
    }

    @Transactional(readOnly = true)
    public Map<String, Long> counts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (ReviewTab tab : ReviewTab.values()) {
            counts.put(tab.key(), videos.countByReviewTab(tab.key()));
        }
        return counts;
    }

    @Transactional(readOnly = true)
    public Page list(String tabKey, int page, int size) {
        ReviewTab tab = ReviewTab.parse(tabKey)
                .orElseThrow(() -> badRequest("알 수 없는 탭: " + tabKey));
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        List<VideoView> items = videos.findByReviewTab(tab.key(), safeSize, (long) safePage * safeSize)
                .stream().map(VideoView::of).toList();
        return new Page(items, videos.countByReviewTab(tab.key()), safePage, safeSize);
    }

    /** 승인(approved)·거절(rejected). 이미 처리된 영상도 다시 바꿀 수 있다. */
    @Transactional
    public VideoView review(long id, String status, Edits edits) {
        if (!APPROVED.equals(status) && !REJECTED.equals(status)) {
            throw badRequest("status 는 approved 또는 rejected 여야 한다");
        }
        Video video = videos.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "영상이 없다: " + id));
        if (video.getTaggedAt() == null) {
            throw badRequest("태깅되지 않은 영상은 검수할 수 없다");
        }
        if (edits != null) {
            validate(edits);
            applyEdits(video, edits);
        }
        if (APPROVED.equals(status) && (video.getRole() == null || video.getFormat() == null)) {
            throw badRequest("승인하려면 역할(role)과 형식(format)이 있어야 한다");
        }
        video.setReviewStatus(status);
        return VideoView.of(videos.save(video));
    }

    private void validate(Edits e) {
        requireIn("role", e.role(), TagVocabulary.ROLES, true);
        requireIn("secondaryRole", e.secondaryRole(), TagVocabulary.ROLES, true);
        requireIn("format", e.format(), TagVocabulary.FORMATS, false);
        requireIn("flowStage", e.flowStage(), TagVocabulary.FLOW_STAGES, true);
        if (e.secondaryRole() != null && e.secondaryRole().equals(e.role())) {
            throw badRequest("secondaryRole 은 role 과 달라야 한다");
        }
        List<String> topics = e.topics() == null ? List.of() : e.topics();
        if (topics.size() > TagVocabulary.MAX_TOPICS
                || topics.stream().anyMatch(t -> t == null || !TagVocabulary.TOPICS.contains(t))
                || topics.stream().distinct().count() != topics.size()) {
            throw badRequest("topics 는 허용 주제 " + TagVocabulary.TOPICS + " 중 중복 없이 최대 "
                    + TagVocabulary.MAX_TOPICS + "개");
        }
        // 8-4 8번: 학습은 공부 주제와 집중 단계가 함께 있어야 한다 (TagResponseParser 와 같은 규칙)
        if (TagVocabulary.ROLE_STUDY.equals(e.role())
                && (!topics.contains(TagVocabulary.TOPIC_STUDY) || !TagVocabulary.STAGE_FOCUS.equals(e.flowStage()))) {
            throw badRequest("역할이 학습이면 주제에 공부가 있고 흐름 단계가 집중이어야 한다");
        }
        List<String> keywords = e.keywords() == null ? List.of() : e.keywords();
        if (keywords.size() > TagVocabulary.MAX_KEYWORDS || keywords.stream().anyMatch(k -> k == null || k.isBlank())) {
            throw badRequest("keywords 는 비어 있지 않은 값 최대 " + TagVocabulary.MAX_KEYWORDS + "개");
        }
    }

    private void applyEdits(Video v, Edits e) {
        List<String> topics = e.topics() == null ? List.of() : List.copyOf(e.topics());
        List<String> keywords = e.keywords() == null ? List.of()
                : e.keywords().stream().map(String::strip).toList();
        boolean changed = !Objects.equals(v.getRole(), e.role())
                || !Objects.equals(v.getSecondaryRole(), e.secondaryRole())
                || !Objects.equals(v.getFormat(), e.format())
                || !Objects.equals(v.getFlowStage(), e.flowStage())
                || !v.getTopics().equals(topics)
                || !v.getKeywords().equals(keywords);
        if (!changed) {
            return;
        }
        if (v.getTagOriginal() == null) {
            v.setTagOriginal(snapshot(v));
        }
        v.setRole(e.role());
        v.setSecondaryRole(e.secondaryRole());
        v.setFormat(e.format());
        v.setFlowStage(e.flowStage());
        v.setTopics(new ArrayList<>(topics));
        v.setKeywords(new ArrayList<>(keywords));
        Map<String, Double> kept = new LinkedHashMap<>(v.getTopicConfidences());
        kept.keySet().retainAll(topics);
        v.setTopicConfidences(kept);
    }

    /** 사람이 고치기 전 AI 판정. 정확도 측정에 쓰므로 판정 필드를 그대로 담는다. */
    private static Map<String, Object> snapshot(Video v) {
        Map<String, Object> original = new LinkedHashMap<>();
        original.put("role", v.getRole());
        original.put("secondaryRole", v.getSecondaryRole());
        original.put("topics", List.copyOf(v.getTopics()));
        original.put("topicConfidences", new LinkedHashMap<>(v.getTopicConfidences()));
        original.put("format", v.getFormat());
        original.put("keywords", List.copyOf(v.getKeywords()));
        original.put("flowStage", v.getFlowStage());
        original.put("roleConfidence", v.getRoleConfidence() == null ? null : v.getRoleConfidence().doubleValue());
        original.put("confidence", v.getConfidence() == null ? null : v.getConfidence().doubleValue());
        return original;
    }

    private static void requireIn(String field, String value, List<String> allowed, boolean nullable) {
        if (value == null ? !nullable : !allowed.contains(value)) {
            throw badRequest(field + " 는 " + (nullable ? "비우거나 " : "") + allowed + " 중 하나");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
