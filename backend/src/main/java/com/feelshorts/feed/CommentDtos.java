package com.feelshorts.feed;

import java.util.List;

/** 댓글 응답. 화면에 필요한 필드만 담는다 (작성자 id·프로필 사진 등은 내보내지 않는다). */
public final class CommentDtos {

    private CommentDtos() {
    }

    public record Comment(String author, String text, long likeCount, String publishedAt) {
    }

    /** disabled 가 true 면 영상 주인이 댓글을 꺼 둔 것이다(items 는 빈 목록). */
    public record CommentPage(List<Comment> items, boolean disabled) {
    }
}
