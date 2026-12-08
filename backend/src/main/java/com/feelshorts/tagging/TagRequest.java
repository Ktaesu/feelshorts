package com.feelshorts.tagging;

import java.util.List;

/**
 * 태깅 입력 (8-1). 설명·해시태그·인기 댓글은 수집 배치가 아직 저장하지 않아 지금은 비어 있다 ("(없음)"으로 보낸다).
 */
public record TagRequest(
        String youtubeId,
        String title,
        String channel,
        Integer durationSeconds,
        String description,
        List<String> hashtags,
        List<String> topComments) {

    /** 유튜브 링크. 모델이 이 주소로 영상을 직접 본다 (쇼츠도 watch 주소로 넣는다). */
    public String videoUrl() {
        return "https://www.youtube.com/watch?v=" + youtubeId;
    }

    /** 사용자 메시지 본문. 없는 항목은 "(없음)" (8-1). */
    public String toPromptText() {
        return """
                영상 링크: %s
                제목: %s
                채널명: %s
                길이: %s
                설명: %s
                해시태그: %s
                인기 댓글: %s
                """.formatted(
                videoUrl(),
                orNone(title),
                orNone(channel),
                durationSeconds == null ? "(없음)" : durationSeconds + "초",
                orNone(description),
                hashtags == null || hashtags.isEmpty() ? "(없음)" : String.join(" ", hashtags),
                topComments == null || topComments.isEmpty() ? "(없음)" : String.join(" / ", topComments));
    }

    private static String orNone(String s) {
        return s == null || s.isBlank() ? "(없음)" : s;
    }
}
