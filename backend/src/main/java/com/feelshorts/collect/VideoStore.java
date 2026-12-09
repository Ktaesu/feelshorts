package com.feelshorts.collect;

import com.feelshorts.video.Video;
import java.util.Collection;
import java.util.Set;

/** 수집 배치가 videos 테이블에서 필요로 하는 것만 모은 창구. 테스트에서는 메모리 가짜로 바꾼다. */
public interface VideoStore {

    /** 이미 videos 에 있는 youtube_id (중복 방지). */
    Set<String> findExistingYoutubeIds(Collection<String> youtubeIds);

    /**
     * 같은 채널의 영상 수 (채널당 최대 개수 판단). channel_id 가 같은 행을 센다.
     * channel_id 컬럼(V5)이 생기기 전에 들어간 행(channel_id 가 null)은 채널 이름이 같으면 같은 채널로 본다.
     */
    long countByChannel(String channelId, String channelName);

    /** 새 영상 저장. 동시에 같은 youtube_id 가 먼저 들어가 있으면 false (예외를 던지지 않는다). */
    boolean saveNew(Video video);
}
