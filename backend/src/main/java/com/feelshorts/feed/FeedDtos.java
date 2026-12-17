package com.feelshorts.feed;

import java.util.List;

/** 공개 피드 응답. 화면에 필요한 필드만 담는다 (evidence, tag_reason, needs_review 등 내부 필드는 내보내지 않는다). */
public final class FeedDtos {

    private FeedDtos() {
    }

    public record FeedItem(String youtubeId, String title, String channel, Integer duration, String role, String format) {
    }

    /** nextCursor 가 null 이면 이 시드의 마지막 페이지다. */
    public record FeedPage(List<FeedItem> items, String nextCursor) {
    }
}
