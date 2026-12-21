package com.feelshorts.collect;

import java.util.List;

/** 수집 배치가 쓰는 YouTube Data API 의 좁은 창구. 테스트에서는 이 인터페이스를 가짜로 바꾼다. */
public interface YouTubeApi {

    /** search.list (100유닛). 영상 id 만 돌려준다. */
    List<String> searchVideoIds(String query);

    /** playlistItems.list (1유닛). 재생목록 첫 페이지의 영상 id. */
    List<String> playlistVideoIds(String playlistId);

    /** videos.list (id 50개까지 1유닛). 응답에 없는 id(삭제·비공개)는 결과에서 빠진다. */
    List<YouTubeVideo> fetchVideos(List<String> ids);

    /**
     * commentThreads.list (1유닛). 인기순 최상위 댓글 첫 페이지(최대 maxResults 개).
     * 댓글이 꺼진 영상이면 {@link CommentsDisabledException}.
     */
    List<YouTubeComment> fetchComments(String videoId, int maxResults);
}
