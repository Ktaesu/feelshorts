package com.feelshorts.tagging;

import com.feelshorts.common.ExcludeKeywordMatcher;
import com.feelshorts.tagging.TagCallException.Kind;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
 *       다음 배치가 다시 집는다(재처리 큐, V2). 그동안 review_status 는 pending 이다.
 *       일시 오류는 시도 횟수에 세지 않고, 영구 실패가 상한(queue.max-failed-attempts)에 닿으면 is_available=false 로 큐에서 뺀다.
 *       하루 처리량 상한(queue.daily-limit)을 넘기면 그날은 더 처리하지 않는다.</li>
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

    public enum Outcome { TAGGED, INVALID_PENDING, QUEUED, QUEUED_PERMANENT, UNAVAILABLE, SKIPPED, FORBIDDEN_SKIPPED }

    public record BatchResult(int tagged, int invalidPending, int queued, int skipped, boolean aborted,
            int unavailable) {
    }

    private final VideoRepository videos;
    private final VideoTagClient client;
    private final TagCallRetrier retrier;
    private final TagResponseParser parser;
    private final TaggingPolicy policy;
    private final ExcludeKeywordMatcher excludeDetector;
    private final TaggingProperties props;
    private final Clock clock;

    public TaggingService(VideoRepository videos, VideoTagClient client, TagCallRetrier retrier,
            TagResponseParser parser, TaggingPolicy policy, ExcludeKeywordMatcher excludeDetector,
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
        int limit = Math.min(props.batchSize(), remainingToday());
        List<Long> ids = limit > 0
                ? videos.findTaggingTargetIds(limit, props.queue().maxFailedAttempts()) : List.of();
        int tagged = 0, invalid = 0, queued = 0, skipped = 0, unavailable = 0;
        int permanentStreak = 0;
        boolean aborted = false;
        for (Long id : ids) {
            try {
                Outcome outcome = tagOne(id);
                switch (outcome) {
                    case TAGGED -> tagged++;
                    case INVALID_PENDING -> invalid++;
                    case QUEUED, QUEUED_PERMANENT -> queued++;
                    case UNAVAILABLE -> unavailable++;
                    case SKIPPED, FORBIDDEN_SKIPPED -> skipped++;
                }
                // 영구 실패가 줄줄이 나오면 영상 문제가 아니라 요청 형식 문제일 수 있다: 더 많은 영상을 건드리기 전에 멈춘다.
                permanentStreak = (outcome == Outcome.QUEUED_PERMANENT || outcome == Outcome.UNAVAILABLE
                        || outcome == Outcome.FORBIDDEN_SKIPPED)
                        ? permanentStreak + 1 : (outcome == Outcome.SKIPPED ? permanentStreak : 0);
                if (permanentStreak >= props.queue().permanentAbortStreak()) {
                    log.error("태깅 배치 중단: 영구 실패가 연속 {}번 나왔다. 요청 형식이나 모델 설정을 확인하세요.", permanentStreak);
                    aborted = true;
                    break;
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
        log.info("태깅 배치 끝: 성공 {}, 응답 검증 실패(pending) {}, 재처리 큐 {}, 볼 수 없음 처리 {}, 건너뜀 {}{}",
                tagged, invalid, queued, unavailable, skipped, aborted ? " (중단됨)" : "");
        return new BatchResult(tagged, invalid, queued, skipped, aborted, unavailable);
    }

    /** 오늘 더 처리할 수 있는 영상 수 (daily-limit 에서 오늘 처리한 수를 뺀 값). 하루는 시계의 시간대 기준 0시에 시작한다. */
    private int remainingToday() {
        Instant startOfDay = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
        long used = videos.countTaggingActivitySince(startOfDay);
        long remaining = props.queue().dailyLimit() - used;
        if (remaining <= 0) {
            log.info("태깅 배치 건너뜀: 오늘 처리 상한({}개)에 닿았다 (오늘 {}개)", props.queue().dailyLimit(), used);
            return 0;
        }
        return (int) Math.min(remaining, Integer.MAX_VALUE);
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
                if (e.kind() == Kind.FORBIDDEN) {
                    // 영상 상태를 건드리지 않는다: 권한이 복구되면 다음 배치에서 그대로 다시 시도된다.
                    log.warn("영상 {} 이번 배치에서 건너뜀 (403, 상태 변경 없음): {}", video.getYoutubeId(), e.getMessage());
                    return Outcome.FORBIDDEN_SKIPPED;
                }
                return markQueued(video, e);
            }
            try {
                TagResult result = parser.parse(raw);
                applyResult(video, result);
                return Outcome.TAGGED;
            } catch (InvalidTagResponseException e) {
                lastViolations = e.violations();
                log.warn("영상 {} 응답이 규칙을 어김({}/{}): {} / 응답 앞부분: {}", video.getYoutubeId(), attempt,
                        MAX_RESPONSE_ATTEMPTS, e.getMessage(), preview(raw));
            }
        }
        applyInvalid(video, lastViolations);
        return Outcome.INVALID_PENDING;
    }

    /** 규칙을 어긴 응답을 로그에서 볼 수 있게 앞부분만 남긴다 (모델 출력이라 비밀값이 아니다). */
    static String preview(String raw) {
        if (raw == null) {
            return "(없음)";
        }
        String oneLine = raw.replaceAll("\\s+", " ").strip();
        return oneLine.length() > 600 ? oneLine.substring(0, 600) + "…" : oneLine;
    }

    private void applyResult(Video v, TagResult r) {
        boolean excludeCandidate = v.isExcludeCandidate() || excludeDetector.matches(v.getTitle(), v.getChannel());
        TaggingPolicy.Decision d = policy.decide(r, excludeCandidate, v.isNeedsReview());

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
        // 태깅은 처음 한 번만 하므로(tagged_at 이 비어 있을 때) 지금 true 인 값은 수집 단계의 길이 확인 표시다. 모델 판정으로 지우지 않는다.
        v.setNeedsReview(r.needsReview() || v.isNeedsReview());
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
    private Outcome markQueued(Video v, TagCallException e) {
        String error = e.getMessage();
        v.setTagFailedAt(Instant.now(clock));
        v.setTagLastError(error != null && error.length() > 500 ? error.substring(0, 500) : error);
        if (e.kind() == Kind.RETRYABLE) {
            // 일시 오류(Gemini 장애 등)는 시도 횟수에 세지 않는다: 장애가 길어져도 멀쩡한 영상이 큐에서 빠지지 않는다.
            videos.save(v);
            log.warn("영상 {} 재처리 큐에 남김 (일시 오류): {}", v.getYoutubeId(), v.getTagLastError());
            return Outcome.QUEUED;
        }
        v.setTagAttempts(v.getTagAttempts() + 1);
        if (v.getTagAttempts() >= props.queue().maxFailedAttempts()) {
            // 영구 실패가 상한에 닿음: 삭제·비공개 등으로 보고 큐에서 빼고 볼 수 없는 영상으로 표시한다.
            v.setAvailable(false);
            videos.save(v);
            log.warn("영상 {} 볼 수 없음 처리 (영구 실패 {}회): {}", v.getYoutubeId(), v.getTagAttempts(), v.getTagLastError());
            return Outcome.UNAVAILABLE;
        }
        videos.save(v);
        log.warn("영상 {} 재처리 큐에 남김 (영구 실패 {}회): {}", v.getYoutubeId(), v.getTagAttempts(), v.getTagLastError());
        return Outcome.QUEUED_PERMANENT;
    }
}
