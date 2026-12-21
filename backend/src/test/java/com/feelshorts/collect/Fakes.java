package com.feelshorts.collect;

import com.feelshorts.video.Video;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 실제 YouTube·DB 없이 수집 로직을 검증하기 위한 메모리 가짜들. */
final class Fakes {

    private Fakes() {
    }

    /** 검색어(또는 재생목록 id) -> 영상 id 목록, 영상 id -> 영상. 호출 횟수를 센다. */
    static class FakeApi implements YouTubeApi {
        final Map<String, List<String>> searchResults = new LinkedHashMap<>();
        final Map<String, List<String>> playlistResults = new LinkedHashMap<>();
        final Map<String, YouTubeVideo> videos = new HashMap<>();
        final List<String> searchCalls = new ArrayList<>();
        final List<String> playlistCalls = new ArrayList<>();
        final List<List<String>> fetchCalls = new ArrayList<>();
        /** 이 검색어를 부르면 던질 예외. */
        final Map<String, RuntimeException> searchFailures = new HashMap<>();
        final List<String> commentCalls = new ArrayList<>();
        final Map<String, List<YouTubeComment>> comments = new HashMap<>();
        /** 이 영상의 댓글을 부르면 던질 예외. */
        final Map<String, RuntimeException> commentFailures = new HashMap<>();
        QuotaLedger ledger; // 쿼터를 흉내 내려면 연결한다 (실제 클라이언트가 하는 일)

        FakeApi video(YouTubeVideo v) {
            videos.put(v.id(), v);
            return this;
        }

        FakeApi search(String query, String... ids) {
            searchResults.put(query, List.of(ids));
            return this;
        }

        @Override
        public List<String> searchVideoIds(String query) {
            searchCalls.add(query);
            if (ledger != null && !ledger.tryReserve(100)) throw new QuotaExhaustedException("예산 소진");
            RuntimeException failure = searchFailures.get(query);
            if (failure != null) throw failure;
            return searchResults.getOrDefault(query, List.of());
        }

        @Override
        public List<String> playlistVideoIds(String playlistId) {
            playlistCalls.add(playlistId);
            if (ledger != null && !ledger.tryReserve(1)) throw new QuotaExhaustedException("예산 소진");
            return playlistResults.getOrDefault(playlistId, List.of());
        }

        @Override
        public List<YouTubeComment> fetchComments(String videoId, int maxResults) {
            commentCalls.add(videoId);
            RuntimeException failure = commentFailures.get(videoId);
            if (failure != null) throw failure;
            return comments.getOrDefault(videoId, List.of());
        }

        @Override
        public List<YouTubeVideo> fetchVideos(List<String> ids) {
            fetchCalls.add(List.copyOf(ids));
            if (ledger != null && !ledger.tryReserve(1)) throw new QuotaExhaustedException("예산 소진");
            return ids.stream().map(videos::get).filter(java.util.Objects::nonNull).toList();
        }
    }

    static class FakeLedger implements QuotaLedger {
        final int budget;
        int used;

        FakeLedger(int budget) {
            this.budget = budget;
        }

        @Override
        public boolean tryReserve(int cost) {
            if (used + cost > budget) return false;
            used += cost;
            return true;
        }

        @Override
        public int usedToday() {
            return used;
        }

        @Override
        public int remainingToday() {
            return Math.max(0, budget - used);
        }

        @Override
        public java.time.LocalDate currentDay() {
            return java.time.LocalDate.of(2026, 12, 9);
        }

        @Override
        public void markExhausted(java.time.LocalDate day) {
            used = budget;
        }
    }

    static class FakeStore implements VideoStore {
        final Map<String, Video> saved = new LinkedHashMap<>();
        final Map<String, Long> preexistingByChannel = new HashMap<>();
        int saveAttempts;

        FakeStore existing(String youtubeId, String channel) {
            return existing(youtubeId, null, channel);
        }

        FakeStore existing(String youtubeId, String channelId, String channel) {
            Video v = new Video(youtubeId, "기존");
            v.setChannelId(channelId);
            v.setChannel(channel);
            saved.put(youtubeId, v);
            return this;
        }

        @Override
        public Set<String> findExistingYoutubeIds(Collection<String> ids) {
            Set<String> found = new HashSet<>(ids);
            found.retainAll(saved.keySet());
            return found;
        }

        @Override
        public long countByChannel(String channelId, String channelName) {
            return saved.values().stream().filter(v -> channelId == null
                    ? channelName != null && channelName.equals(v.getChannel())
                    : v.getChannelId() != null
                            ? v.getChannelId().equals(channelId)
                            : channelName != null && channelName.equals(v.getChannel())).count();
        }

        @Override
        public boolean saveNew(Video video) {
            saveAttempts++;
            return saved.putIfAbsent(video.getYoutubeId(), video) == null;
        }
    }

    static class FakeSearchLog implements SearchLog {
        final Map<String, Instant> lastUsed = new HashMap<>();
        final List<String> records = new ArrayList<>();

        @Override
        public boolean usedSince(Kind kind, String key, Instant since) {
            Instant at = lastUsed.get(kind + ":" + key);
            return at != null && !at.isBefore(since);
        }

        @Override
        public void record(Kind kind, String key, int units, int results, int saved) {
            records.add(kind + ":" + key + ":" + units + ":" + results + ":" + saved);
            lastUsed.put(kind + ":" + key, Instant.now());
        }
    }
}
