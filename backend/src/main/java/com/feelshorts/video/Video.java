package com.feelshorts.video;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 영상과 태그 결과. 값의 의미와 허용 목록은 docs/tag-guide.md 와 V1__create_videos.sql 을 따른다.
 * role·format 등은 한글 값 그대로 문자열로 저장하고, 허용 값은 DB CHECK 제약이 막는다.
 */
@Entity
@Table(name = "videos")
@DynamicUpdate // 바뀐 컬럼만 UPDATE: 상태만 바꾸는 검수 저장이 동시에 고친 태그·tag_original 을 옛 값으로 되돌리지 않게 한다
public class Video {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "youtube_id", nullable = false, unique = true, length = 32)
    private String youtubeId;

    @Column(nullable = false)
    private String title;

    private String channel;

    /** YouTube 채널 id (V5). 채널당 상한 집계에 쓴다. 이 컬럼이 생기기 전 행은 null. */
    @Column(name = "channel_id", length = 64)
    private String channelId;

    /** 초 단위. */
    private Integer duration;

    @Column(name = "created_at", nullable = false, updatable = false)
    @CreationTimestamp
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    @UpdateTimestamp
    private Instant updatedAt;

    private String role;

    @Column(name = "secondary_role")
    private String secondaryRole;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> topics = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "topic_confidences", nullable = false, columnDefinition = "jsonb")
    private Map<String, Double> topicConfidences = Map.of();

    private String format;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> keywords = new ArrayList<>();

    @Column(name = "flow_stage")
    private String flowStage;

    @Column(name = "role_confidence", precision = 3, scale = 2)
    private BigDecimal roleConfidence;

    @Column(precision = 3, scale = 2)
    private BigDecimal confidence;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> evidence = new ArrayList<>();

    @Column(name = "tag_reason")
    private String tagReason;

    @Column(nullable = false)
    private boolean unsafe;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "unsafe_reasons", nullable = false, columnDefinition = "smallint[]")
    private List<Short> unsafeReasons = new ArrayList<>();

    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "needs_review_reasons", nullable = false, columnDefinition = "smallint[]")
    private List<Short> needsReviewReasons = new ArrayList<>();

    @Column(name = "is_promotional", nullable = false)
    private boolean promotional;

    @Column(nullable = false)
    private boolean excluded;

    @Column(name = "exclude_reason")
    private String excludeReason;

    @Column(name = "exclude_candidate", nullable = false)
    private boolean excludeCandidate;

    /** auto / pending / approved / rejected. 초기에는 auto 를 쓰지 않는다 (6-4). */
    @Column(name = "review_status", nullable = false)
    private String reviewStatus = "pending";

    @Column(name = "tagged_at")
    private Instant taggedAt;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "is_available", nullable = false)
    private boolean available = true;

    /** 호출 실패로 재처리 큐에 들어간 횟수 (V2). */
    @Column(name = "tag_attempts", nullable = false)
    private int tagAttempts;

    @Column(name = "tag_failed_at")
    private Instant tagFailedAt;

    @Column(name = "tag_last_error")
    private String tagLastError;

    @Column(name = "tag_model")
    private String tagModel;

    /** 사람이 처음 태그를 고치기 전의 AI 판정 (V3). 고친 적이 없으면 null. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tag_original", columnDefinition = "jsonb")
    private Map<String, Object> tagOriginal;

    protected Video() {
    }

    public Video(String youtubeId, String title) {
        this.youtubeId = youtubeId;
        this.title = title;
    }

    public Long getId() { return id; }
    public String getYoutubeId() { return youtubeId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public String getChannelId() { return channelId; }
    public void setChannelId(String channelId) { this.channelId = channelId; }
    public Integer getDuration() { return duration; }
    public void setDuration(Integer duration) { this.duration = duration; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getSecondaryRole() { return secondaryRole; }
    public void setSecondaryRole(String secondaryRole) { this.secondaryRole = secondaryRole; }
    public List<String> getTopics() { return topics; }
    public void setTopics(List<String> topics) { this.topics = topics; }
    public Map<String, Double> getTopicConfidences() { return topicConfidences; }
    public void setTopicConfidences(Map<String, Double> topicConfidences) { this.topicConfidences = topicConfidences; }
    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }
    public List<String> getKeywords() { return keywords; }
    public void setKeywords(List<String> keywords) { this.keywords = keywords; }
    public String getFlowStage() { return flowStage; }
    public void setFlowStage(String flowStage) { this.flowStage = flowStage; }
    public BigDecimal getRoleConfidence() { return roleConfidence; }
    public void setRoleConfidence(BigDecimal roleConfidence) { this.roleConfidence = roleConfidence; }
    public BigDecimal getConfidence() { return confidence; }
    public void setConfidence(BigDecimal confidence) { this.confidence = confidence; }
    public List<String> getEvidence() { return evidence; }
    public void setEvidence(List<String> evidence) { this.evidence = evidence; }
    public String getTagReason() { return tagReason; }
    public void setTagReason(String tagReason) { this.tagReason = tagReason; }
    public boolean isUnsafe() { return unsafe; }
    public void setUnsafe(boolean unsafe) { this.unsafe = unsafe; }
    public List<Short> getUnsafeReasons() { return unsafeReasons; }
    public void setUnsafeReasons(List<Short> unsafeReasons) { this.unsafeReasons = unsafeReasons; }
    public boolean isNeedsReview() { return needsReview; }
    public void setNeedsReview(boolean needsReview) { this.needsReview = needsReview; }
    public List<Short> getNeedsReviewReasons() { return needsReviewReasons; }
    public void setNeedsReviewReasons(List<Short> needsReviewReasons) { this.needsReviewReasons = needsReviewReasons; }
    public boolean isPromotional() { return promotional; }
    public void setPromotional(boolean promotional) { this.promotional = promotional; }
    public boolean isExcluded() { return excluded; }
    public void setExcluded(boolean excluded) { this.excluded = excluded; }
    public String getExcludeReason() { return excludeReason; }
    public void setExcludeReason(String excludeReason) { this.excludeReason = excludeReason; }
    public boolean isExcludeCandidate() { return excludeCandidate; }
    public void setExcludeCandidate(boolean excludeCandidate) { this.excludeCandidate = excludeCandidate; }
    public String getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(String reviewStatus) { this.reviewStatus = reviewStatus; }
    public Instant getTaggedAt() { return taggedAt; }
    public void setTaggedAt(Instant taggedAt) { this.taggedAt = taggedAt; }
    public Instant getLastCheckedAt() { return lastCheckedAt; }
    public void setLastCheckedAt(Instant lastCheckedAt) { this.lastCheckedAt = lastCheckedAt; }
    public int getTagAttempts() { return tagAttempts; }
    public void setTagAttempts(int tagAttempts) { this.tagAttempts = tagAttempts; }
    public Instant getTagFailedAt() { return tagFailedAt; }
    public void setTagFailedAt(Instant tagFailedAt) { this.tagFailedAt = tagFailedAt; }
    public String getTagLastError() { return tagLastError; }
    public void setTagLastError(String tagLastError) { this.tagLastError = tagLastError; }
    public String getTagModel() { return tagModel; }
    public void setTagModel(String tagModel) { this.tagModel = tagModel; }
    public Map<String, Object> getTagOriginal() { return tagOriginal; }
    public void setTagOriginal(Map<String, Object> tagOriginal) { this.tagOriginal = tagOriginal; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
}
