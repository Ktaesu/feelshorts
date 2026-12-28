package com.feelshorts.feed;

import com.feelshorts.collect.CommentsDisabledException;
import com.feelshorts.collect.QuotaExhaustedException;
import com.feelshorts.collect.YouTubeApi;
import com.feelshorts.collect.YouTubeApiException;
import com.feelshorts.collect.YouTubeComment;
import com.feelshorts.feed.CommentDtos.Comment;
import com.feelshorts.feed.CommentDtos.CommentPage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 영상의 인기 댓글. YouTube 쿼터(수집 배치와 같은 장부)를 아끼려고 두 가지를 지킨다.
 * <ul>
 *   <li>피드에 실제로 나가는 영상(승인·노출 가능)의 댓글만 준다. 아무 id 나 넣어 쿼터를 쓰게 하는 통로가 되지 않게 한다.
 *   <li>영상별로 결과를 {@value #TTL_HOURS}시간 캐시한다(댓글이 꺼진 영상 포함). 같은 영상은 그 시간 동안 YouTube 를 다시 부르지 않는다.
 * </ul>
 * 캐시는 메모리에만 있고 서버를 다시 띄우면 비워진다. 항목이 {@value #MAX_ENTRIES}개를 넘으면 오래된 것부터 버린다.
 */
@Service
public class CommentService {

    static final int PAGE_SIZE = 20;
    static final int TTL_HOURS = 6;
    static final int MAX_ENTRIES = 1000;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{6,20}");
    private static final Logger log = LoggerFactory.getLogger(CommentService.class);

    private final JdbcTemplate jdbc;
    private final YouTubeApi api;
    private final Clock clock;
    private final Map<String, Cached> cache = new LinkedHashMap<>();
    private final Map<String, CompletableFuture<CommentPage>> inFlight = new HashMap<>();

    public CommentService(JdbcTemplate jdbc, YouTubeApi api, Clock clock) {
        this.jdbc = jdbc;
        this.api = api;
        this.clock = clock;
    }

    public CommentPage comments(String youtubeId) {
        if (youtubeId == null || !ID.matcher(youtubeId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "youtubeId 가 올바르지 않다");
        }
        if (!servable(youtubeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "영상을 찾을 수 없다");
        }
        Instant now = clock.instant();
        // 같은 영상의 진행 중 요청은 하나만 YouTube 에 보내고 결과를 나눠 쓴다(쿼터 중복 소비 방지).
        // 캐시 확인과 진행 중 요청 등록은 한 잠금 안에서 해야 그 사이에 끝난 요청의 결과를 놓치지 않는다.
        CompletableFuture<CommentPage> mine = new CompletableFuture<>();
        CompletableFuture<CommentPage> running;
        synchronized (cache) {
            Cached hit = cache.get(youtubeId);
            if (hit != null && hit.expiresAt().isAfter(now)) return hit.page();
            running = inFlight.putIfAbsent(youtubeId, mine);
        }
        if (running != null) {
            try {
                return running.join();
            } catch (CompletionException e) {
                if (e.getCause() instanceof RuntimeException re) throw re;
                throw e;
            }
        }
        try {
            CommentPage page = load(youtubeId);
            synchronized (cache) {
                cache.remove(youtubeId);
                cache.put(youtubeId, new Cached(page, now.plus(Duration.ofHours(TTL_HOURS))));
                while (cache.size() > MAX_ENTRIES) {
                    cache.remove(cache.keySet().iterator().next());
                }
            }
            mine.complete(page);
            return page;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            synchronized (cache) {
                inFlight.remove(youtubeId);
            }
        }
    }

    private CommentPage load(String youtubeId) {
        try {
            List<YouTubeComment> raw = api.fetchComments(youtubeId, PAGE_SIZE);
            List<Comment> items = raw.stream()
                    .map(c -> new Comment(c.author() == null ? "" : c.author(), c.text(), c.likeCount(), c.publishedAt()))
                    .toList();
            return new CommentPage(items, false);
        } catch (CommentsDisabledException e) {
            return new CommentPage(List.of(), true);
        } catch (QuotaExhaustedException e) {
            log.warn("댓글 조회 못 함(쿼터): {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "지금은 댓글을 불러올 수 없다. 잠시 뒤 다시 시도해 달라");
        } catch (YouTubeApiException e) {
            log.warn("댓글 조회 실패: {}", e.getMessage()); // 메시지에는 키가 들어가지 않는다
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "댓글을 불러오지 못했다");
        }
    }

    /** 피드({@link FeedService})가 내보내는 조건과 같다. */
    private boolean servable(String youtubeId) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM videos
                WHERE youtube_id = ? AND review_status = ?
                  AND NOT excluded AND NOT unsafe AND is_available
                """, Integer.class, youtubeId, FeedService.APPROVED);
        return n != null && n > 0;
    }

    private record Cached(CommentPage page, Instant expiresAt) {
    }
}
