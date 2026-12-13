package com.feelshorts.collect;

import com.feelshorts.video.Video;
import java.util.Collection;
import java.util.Set;

/** 수집 배치가 videos 테이블에서 필요로 하는 것만 모은 창구. 테스트에서는 메모리 가짜로 바꾼다. */
public interface VideoStore {

    /** 이미 videos 에 있는 youtube_id (중복 방지). */
    Set<String> findExistingYoutubeIds(Collection<String> youtubeIds);

    /**
     * 같은 채널의 영상 수 (채널당 최대 개수 판단).
     * channelId 가 있으면 channel_id 가 같은 행과, channel_id 가 없는 기존 행(V5 이전) 중 이름이 같은 행을 센다.
     * channelId 가 없으면(API 가 안 줬을 때) channel_id 가 있든 없든 이름이 같은 행을 센다.
     */
    long countByChannel(String channelId, String channelName);

    /** 새 영상 저장. 동시에 같은 youtube_id 가 먼저 들어가 있으면 false (예외를 던지지 않는다). */
    boolean saveNew(Video video);
}
