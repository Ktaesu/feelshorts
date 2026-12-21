package com.feelshorts.collect;

/** 영상 주인이 댓글을 꺼 둔 영상 (commentThreads.list 의 403 commentsDisabled). 오류가 아니라 정상 상태다. */
public class CommentsDisabledException extends YouTubeApiException {

    public CommentsDisabledException(String message) {
        super(message, 403);
    }
}
