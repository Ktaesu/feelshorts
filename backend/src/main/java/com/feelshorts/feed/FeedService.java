package com.feelshorts.feed;

import com.feelshorts.feed.FeedDtos.FeedItem;
import com.feelshorts.feed.FeedDtos.FeedPage;
import com.feelshorts.tagging.TagVocabulary;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 공개 피드. 역할 하나의 승인된 영상을 "시드로 섞은 고정 순서"로 내보낸다.
 * 순서 키는 md5(seed || youtube_id) 이고 커서는 (시드, 마지막 키, 마지막 id) 라서, 같은 커서로 이어 가면 중복도 누락도 없다.
 * 첫 요청(커서 없음)은 새 시드를 뽑으므로 매번 다른 순서가 나온다. 서버는 상태를 갖지 않는다.
 */
@Service
public class FeedService {

    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_SIZE = 30;
    static final String APPROVED = "approved";

    private static final Pattern CURSOR = Pattern.compile("([0-9a-f]{16}):([0-9a-f]{32}):(\\d{1,18})");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;

    public FeedService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public FeedPage page(String role, int size, String cursor) {
        if (role == null || !TagVocabulary.ROLES.contains(role)) {
            throw bad("role 은 " + String.join(", ", TagVocabulary.ROLES) + " 중 하나여야 한다");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw bad("size 는 1 이상 " + MAX_SIZE + " 이하여야 한다");
        }
        String seed;
        String lastKey = "";
        long lastId = 0;
        if (cursor == null || cursor.isBlank()) {
            byte[] b = new byte[8];
            RANDOM.nextBytes(b);
            seed = HexFormat.of().formatHex(b);
        } else {
            Matcher m = CURSOR.matcher(decode(cursor));
            if (!m.matches()) {
                throw bad("cursor 가 올바르지 않다");
            }
            seed = m.group(1);
            lastKey = m.group(2);
            lastId = Long.parseLong(m.group(3));
        }

        // size+1 개를 읽어 다음 페이지가 있는지 본다.
        List<Row> rows = jdbc.query("""
                SELECT * FROM (
                    SELECT id, youtube_id, title, channel, duration, role, format,
                           md5(? || youtube_id) COLLATE "C" AS k
                    FROM videos
                    WHERE role = ? AND review_status = ?
                      AND NOT excluded AND NOT unsafe AND is_available
                ) t
                WHERE (k, id) > (?, ?)
                ORDER BY k, id
                LIMIT ?
                """,
                (rs, i) -> new Row(rs.getLong("id"), rs.getString("k"),
                        new FeedItem(rs.getString("youtube_id"), rs.getString("title"), rs.getString("channel"),
                                (Integer) rs.getObject("duration"), rs.getString("role"), rs.getString("format"))),
                seed, role, APPROVED, lastKey, lastId, size + 1);

        boolean more = rows.size() > size;
        List<Row> page = more ? rows.subList(0, size) : rows;
        String next = null;
        if (more) {
            Row last = page.get(page.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString((seed + ":" + last.key() + ":" + last.id()).getBytes(StandardCharsets.UTF_8));
        }
        return new FeedPage(page.stream().map(Row::item).toList(), next);
    }

    private static String decode(String cursor) {
        try {
            return new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw bad("cursor 가 올바르지 않다");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record Row(long id, String key, FeedItem item) {
    }
}
