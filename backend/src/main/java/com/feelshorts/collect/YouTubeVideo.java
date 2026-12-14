package com.feelshorts.collect;

/** videos.list 응답에서 수집에 필요한 값만 뽑은 것. 값이 없으면 null (필터가 판단한다). */
public record YouTubeVideo(
        String id,
        String title,
        String description,
        String channelId,
        String channelTitle,
        String defaultLanguage,
        String defaultAudioLanguage,
        Integer durationSeconds,
        Boolean embeddable,
        Boolean madeForKids,
        String privacyStatus,
        String uploadStatus,
        String liveBroadcastContent,
        /** 수집 지역에서 시청이 막혀 있으면 true. */
        boolean blockedInRegion,
        Long viewCount,
        Long likeCount,
        Long commentCount,
        /** part=player 의 embedWidth/embedHeight. 영상 비율을 따른다. 응답에 없으면 null. */
        Integer embedWidth,
        Integer embedHeight) {

    public static Builder builder(String id) {
        return new Builder(id);
    }

    /** 파서와 테스트에서 쓰는 빌더. 기본값은 "모든 필터를 통과하는 한국어 40초 영상"이다. */
    public static final class Builder {
        private final String id;
        private String title = "제목";
        private String description = "";
        private String channelId = "UCchannel";
        private String channelTitle = "채널";
        private String defaultLanguage;
        private String defaultAudioLanguage = "ko";
        private Integer durationSeconds = 40;
        private Boolean embeddable = true;
        private Boolean madeForKids = false;
        private String privacyStatus = "public";
        private String uploadStatus = "processed";
        private String liveBroadcastContent = "none";
        private boolean blockedInRegion;
        private Long viewCount = 100_000L;
        private Long likeCount = 5_000L;
        private Long commentCount = 300L;
        private Integer embedWidth;
        private Integer embedHeight;

        private Builder(String id) {
            this.id = id;
        }

        public Builder title(String v) { title = v; return this; }
        public Builder description(String v) { description = v; return this; }
        public Builder channelId(String v) { channelId = v; return this; }
        public Builder channelTitle(String v) { channelTitle = v; return this; }
        public Builder defaultLanguage(String v) { defaultLanguage = v; return this; }
        public Builder defaultAudioLanguage(String v) { defaultAudioLanguage = v; return this; }
        public Builder durationSeconds(Integer v) { durationSeconds = v; return this; }
        public Builder embeddable(Boolean v) { embeddable = v; return this; }
        public Builder madeForKids(Boolean v) { madeForKids = v; return this; }
        public Builder privacyStatus(String v) { privacyStatus = v; return this; }
        public Builder uploadStatus(String v) { uploadStatus = v; return this; }
        public Builder liveBroadcastContent(String v) { liveBroadcastContent = v; return this; }
        public Builder blockedInRegion(boolean v) { blockedInRegion = v; return this; }
        public Builder viewCount(Long v) { viewCount = v; return this; }
        public Builder likeCount(Long v) { likeCount = v; return this; }
        public Builder commentCount(Long v) { commentCount = v; return this; }
        public Builder embedSize(Integer w, Integer h) { embedWidth = w; embedHeight = h; return this; }

        public YouTubeVideo build() {
            return new YouTubeVideo(id, title, description, channelId, channelTitle, defaultLanguage,
                    defaultAudioLanguage, durationSeconds, embeddable, madeForKids, privacyStatus, uploadStatus,
                    liveBroadcastContent, blockedInRegion, viewCount, likeCount, commentCount, embedWidth, embedHeight);
        }
    }
}
