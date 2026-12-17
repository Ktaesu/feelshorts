package com.feelshorts.collect;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 8-4 앞단의 기계 필터 (AI 를 부르기 전에 버린다). 순서대로 보고 처음 걸린 이유 하나만 돌려준다.
 * 중복(DB)과 채널당 개수는 DB 를 봐야 해서 {@link CollectionService} 가 따로 처리한다.
 */
@Component
public class CandidateFilter {

    private static final Pattern HANGUL = Pattern.compile("[\\uAC00-\\uD7A3]");

    public enum Reject {
        NOT_PUBLIC,        // 비공개·미등록, 처리 중, 라이브
        NOT_EMBEDDABLE,    // status.embeddable != true (값이 없어도 막는다: 약관 위반 방지)
        REGION_BLOCKED,
        MADE_FOR_KIDS,     // madeForKids 이거나 selfDeclaredMadeForKids
        DURATION_UNKNOWN,
        TOO_SHORT,
        TOO_LONG,          // 쇼츠 판별 상한 초과 (기본 180초)
        NOT_VERTICAL,      // 가로 영상 (embed 비율이 maxAspectRatio 초과)
        NOT_KOREAN,
        LOW_VIEWS,
        LOW_LIKE_RATIO,    // 좋아요를 숨겼으면 비율을 알 수 없어 버린다
        LOW_COMMENTS       // 댓글이 꺼져 있으면 숫자가 없어 버린다
    }

    /** 통과(accept) 또는 탈락(reject). needsHumanCheck 는 61~180초처럼 통과했지만 사람이 길이를 확인해야 하는 경우. */
    public record Decision(Reject reject, boolean needsHumanCheck) {
        public boolean accepted() {
            return reject == null;
        }
    }

    private final CollectProperties.Filter f;

    public CandidateFilter(CollectProperties props) {
        this.f = props.filter();
    }

    public Decision evaluate(YouTubeVideo v) {
        if (!"public".equals(v.privacyStatus()) || !"processed".equals(v.uploadStatus())
                || (v.liveBroadcastContent() != null && !"none".equals(v.liveBroadcastContent()))) {
            return reject(Reject.NOT_PUBLIC);
        }
        if (!Boolean.TRUE.equals(v.embeddable())) return reject(Reject.NOT_EMBEDDABLE);
        if (v.blockedInRegion()) return reject(Reject.REGION_BLOCKED);
        if (!Boolean.FALSE.equals(v.madeForKids())) return reject(Reject.MADE_FOR_KIDS); // true 이거나 모르면 버린다

        Integer d = v.durationSeconds();
        if (d == null) return reject(Reject.DURATION_UNKNOWN);
        if (d < f.minDurationSeconds()) return reject(Reject.TOO_SHORT);
        if (d > f.maxDurationSeconds()) return reject(Reject.TOO_LONG);

        if (f.maxAspectRatio() > 0 && v.embedWidth() != null && v.embedHeight() != null
                && (double) v.embedWidth() / v.embedHeight() > f.maxAspectRatio()) {
            return reject(Reject.NOT_VERTICAL);
        }

        if (!isKorean(v)) return reject(Reject.NOT_KOREAN);

        if (f.minViews() > 0 && (v.viewCount() == null || v.viewCount() < f.minViews())) {
            return reject(Reject.LOW_VIEWS);
        }
        if (f.minLikeRatio() > 0) {
            if (v.likeCount() == null || v.viewCount() == null || v.viewCount() == 0
                    || (double) v.likeCount() / v.viewCount() < f.minLikeRatio()) {
                return reject(Reject.LOW_LIKE_RATIO);
            }
        }
        if (f.minComments() > 0 && (v.commentCount() == null || v.commentCount() < f.minComments())) {
            return reject(Reject.LOW_COMMENTS);
        }
        return new Decision(null, d > f.humanCheckAboveSeconds());
    }

    /**
     * 오디오 언어(없으면 기본 언어)가 있으면 그 값이 ko 계열인지로 판단한다.
     * 둘 다 비어 있으면(한국 영상 대부분) 제목이나 채널명에 한글이 있는지로 판단한다.
     */
    static boolean isKorean(YouTubeVideo v) {
        String lang = firstNonBlank(v.defaultAudioLanguage(), v.defaultLanguage());
        if (lang != null) {
            return lang.toLowerCase().startsWith("ko");
        }
        return hasHangul(v.title()) || hasHangul(v.channelTitle());
    }

    private static boolean hasHangul(String s) {
        return s != null && HANGUL.matcher(s).find();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }

    private static Decision reject(Reject r) {
        return new Decision(r, false);
    }
}
