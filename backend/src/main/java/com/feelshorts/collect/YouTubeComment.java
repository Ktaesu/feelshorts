package com.feelshorts.collect;

/** commentThreads.list 의 최상위 댓글 하나. text 는 textFormat=plainText 로 받은 일반 텍스트다. */
public record YouTubeComment(String author, String text, long likeCount, String publishedAt) {
}
