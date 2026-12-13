package com.feelshorts.collect;

import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class JdbcVideoStore implements VideoStore {

    private final JdbcTemplate jdbc;
    private final VideoRepository videos;

    public JdbcVideoStore(JdbcTemplate jdbc, VideoRepository videos) {
        this.jdbc = jdbc;
        this.videos = videos;
    }

    @Override
    public Set<String> findExistingYoutubeIds(Collection<String> youtubeIds) {
        if (youtubeIds.isEmpty()) return Set.of();
        String[] ids = youtubeIds.toArray(String[]::new);
        return new HashSet<>(jdbc.queryForList(
                "SELECT youtube_id FROM videos WHERE youtube_id = ANY (?)", String.class, (Object) ids));
    }

    @Override
    public long countByChannel(String channelId, String channelName) {
        Long n = channelId == null
                ? jdbc.queryForObject("SELECT count(*) FROM videos WHERE channel = ?", Long.class, channelName)
                : jdbc.queryForObject(
                        "SELECT count(*) FROM videos WHERE channel_id = ? OR (channel_id IS NULL AND channel = ?)",
                        Long.class, channelId, channelName);
        return n == null ? 0 : n;
    }

    @Override
    public boolean saveNew(Video video) {
        try {
            videos.saveAndFlush(video);
            return true;
        } catch (DataIntegrityViolationException e) {
            return false; // uq_videos_youtube_id: 다른 실행이 먼저 넣었다
        }
    }
}
