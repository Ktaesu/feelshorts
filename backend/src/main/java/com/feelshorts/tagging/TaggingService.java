package com.feelshorts.tagging;

import com.feelshorts.tagging.TagCallException.Kind;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 태깅 배치의 본체. 태깅 대상(tagged_at IS NULL, is_available)을 읽어 한 영상씩 처리한다.
 *
 * <ul>
 *   <li>호출은 {@link TagCallRetrier} 가 5회까지 재시도한다. 끝내 실패하면 tagged_at 을 비워 둔 채 실패 기록만 남겨
 *       다음 배치가 다시 집는다(재처리 큐, V2). 그동안 review_status 는 pending 이다.</li>
 *   <li>응답이 규칙을 어기면({@link InvalidTagResponseException}) 그 응답을 버리고 한 번 더 호출한다.
 *       그래도 어기면 태그 없이 pending 으로 저장한다(tagged_at 포함, 사유는 tag_reason).</li>
 *   <li>성공하면 8-4 규칙({@link TaggingPolicy})을 적용해 저장하고 tagged_at 을 채운다. 영상마다 한 번만 태깅한다.</li>
 * </ul>
 *
 * 외부 호출(분 단위로 걸릴 수 있음) 동안 DB 트랜잭션을 잡지 않는다. 영상마다 저장은 한 번의 save 로 끝난다.
 */
@Service
public class TaggingService {

    private static final Logger log = LoggerFactory.getLogger(TaggingService.class);
    /** 응답 규칙 위반 시 재시도 횟수 (8-4 8번: 재시도 1회 = 최대 2번 호출). */
    private static final int MAX_RESPONSE_ATTEMPTS = 2;

    public enum Outcome { TAGGED, INVALID_PENDING, QUEUED, SKIPPED }

    public record BatchResult(int tagged, int invalidPending, int queued, int skipped, boolean aborted) {
    }

    private final VideoRepository videos;
    private final VideoTagClient client;
    private final TagCallRetrier retrier;
    private final TagResponseParser parser;
    private final TaggingPolicy policy;
    private final ExcludeCandidateDetector excludeDetector;
    private final TaggingProperties props;
    private final Clock clock;

    public TaggingService(VideoRepository videos, VideoTagClient client, TagCallRetrier retrier,
            TagResponseParser parser, TaggingPolicy policy, ExcludeCandidateDetector excludeDetector,
            TaggingProperties props, Clock clock) {
        this.videos = videos;
        this.client = client;
        this.retrier = retrier;
        this.parser = parser;
        this.policy = policy;
        this.excludeDetector = excludeDetector;
        this.props = props;
        this.clock = clock;
    }

    /** 한 번의 배치 실행. 영상 하나가 실패해도 나머지는 계속한다. 설정·인증 오류(FATAL)면 멈춘다. */
    public BatchResult runBatch() {
        List<Long> ids = props.batchSize() > 0 ? videos.findTaggingTargetIds(props.batchSize()) : List.of();
        int tagged = 0, invalid = 0, queued = 0, skipped = 0;
        boolean aborted = false;
        for (Long id : ids) {
            try {
                switch (tagOne(id)) {
                    case TAGGED -> tagged++;
                    case INVALID_PENDING -> invalid++;
                    case QUEUED -> queued++;
                    case SKIPPED -> skipped++;
                }
            } catch (TagCallException e) { // FATAL 만 여기까지 온다
                log.error("태깅 배치 중단: {}", e.getMessage());
                aborted = true;
                break;
            } catch (RuntimeException e) {
                // 예상 밖 오류(DB 등)는 그 영상만 건너뛰고 다음 배치에서 다시 집는다 (tagged_at 이 그대로 NULL).
                log.error("영상 {} 태깅 중 예상 밖 오류: {}", id, e.toString());
                queued++;
            }
        }
        log.info("태깅 배치 끝: 성공 {}, 응답 검증 실패(pending) {}, 재처리 큐 {}, 건너뜀 {}{}",
                tagged, invalid, queued, skipped, aborted ? " (중단됨)" : "");
        return new BatchResult(tagged, invalid, queued, skipped, aborted);
    }

    /** 영상 하나를 태깅한다. FATAL 호출 오류는 영상을 건드리지 않고 그대로 던진다. */
    public Outcome tagOne(Long id) {
        Video video = videos.findById(id).orElse(null);
        // 영상마다 한 번만: 이미 태깅됐거나 볼 수 없는 영상은 건드리지 않는다
        if (video == null || video.getTaggedAt() != null || !video.isAvailable()) {
            return Outcome.SKIPPED;
        }
        TagRequest request = new TagRequest(video.getYoutubeId(), video.getTitle(), video.getChannel(),
                video.getDuration(), null, List.of(), List.of());

        List<String> lastViolations = List.of();
        for (int attempt = 1; attempt <= MAX_RESPONSE_ATTEMPTS; attempt++) {
            String raw;
            try {
                raw = retrier.call(() -> client.requestTags(request));
            } catch (TagCallException e) {
                if (e.kind() == Kind.FATAL) {
                    throw e;
                }
                markQueued(video, e.getMessage());
                return Outcome.QUEUED;
            }
            try {
                TagResult result = parser.parse(raw);
                applyResult(video, result);
                return Outcome.TAGGED;
            } catch (InvalidTagResponseException e) {
                lastViolations = e.violations();
                log.warn("영상 {} 응답이 규칙을 어김({}/{}): {}", video.getYoutubeId(), attempt, MAX_RESPONSE_ATTEMPTS,
                        e.getMessage());
            }
        }
        applyInvalid(video, lastViolations);
        return Outcome.INVALID_PENDING;
    }

    private void applyResult(Video v, TagResult r) {
        boolean excludeCandidate = v.isExcludeCandidate() || excludeDetector.matches(v.getTitle(), v.getChannel());
        TaggingPolicy.Decision d = policy.decide(r, excludeCandidate);

        v.setRole(r.role());
        v.setSecondaryRole(r.secondaryRole());
        v.setTopics(new ArrayList<>(d.topics()));
        v.setTopicConfidences(d.topicConfidences());
        v.setFlowStage(r.flowStage());
        v.setFormat(r.format());
        v.setKeywords(new ArrayList<>(r.keywords()));
        v.setRoleConfidence(r.roleConfidence());
        v.setConfidence(d.finalConfidence());
        v.setEvidence(new ArrayList<>(r.evidence()));
        v.setTagReason(r.reason());
        v.setUnsafe(r.unsafe());
        v.setUnsafeReasons(new ArrayList<>(r.unsafeReasons()));
        v.setNeedsReview(r.needsReview());
        v.setNeedsReviewReasons(new ArrayList<>(r.needsReviewReasons()));
        v.setPromotional(r.promotional());
        // 제외 판정은 삭제하지 않고 표시와 관심사 keywords 를 보존한다 (8-4 9번). 승인 경로는 pending.
        v.setExcluded(r.exclude());
        v.setExcludeReason(r.exclude() ? r.excludeReason() : null);
        v.setExcludeCandidate(excludeCandidate);
        v.setReviewStatus(d.reviewStatus());
        finishTagging(v);
    }

    /** 응답을 두 번 받아도 규칙을 어김: 태그 없이 pending 으로 저장한다 (8-4 8번). 검수자가 사유를 볼 수 있게 tag_reason 에 남긴다. */
    private void applyInvalid(Video v, List<String> violations) {
        v.setRole(null);
        v.setSecondaryRole(null);
        v.setTopics(new ArrayList<>());
        v.setTopicConfidences(Map.of());
        v.setFlowStage(null);
        v.setFormat(null);
        v.setKeywords(new ArrayList<>());
        v.setRoleConfidence(null);
        v.setConfidence(null);
        v.setEvidence(new ArrayList<>());
        v.setTagReason("[검증 실패] " + String.join("; ", violations));
        v.setExcluded(false);
        v.setExcludeReason(null);
        v.setExcludeCandidate(v.isExcludeCandidate() || excludeDetector.matches(v.getTitle(), v.getChannel()));
        v.setReviewStatus(TagVocabulary.STATUS_PENDING);
        finishTagging(v);
    }

    private void finishTagging(Video v) {
        v.setTaggedAt(Instant.now(clock));
        v.setTagModel(props.model());
        v.setTagLastError(null);
        videos.save(v);
    }

    /** 호출이 끝내 실패: tagged_at 은 NULL 로 두고 큐 기록만 남긴다. 다음 배치가 다시 집는다. review_status 는 그대로 pending. */
    private void markQueued(Video v, String error) {
        v.setTagAttempts(v.getTagAttempts() + 1);
        v.setTagFailedAt(Instant.now(clock));
        v.setTagLastError(error != null && error.length() > 500 ? error.substring(0, 500) : error);
        videos.save(v);
        log.warn("영상 {} 재처리 큐에 남김 (실패 {}회): {}", v.getYoutubeId(), v.getTagAttempts(), v.getTagLastError());
    }
}
