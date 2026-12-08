package com.feelshorts.collect;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class JdbcSearchLog implements SearchLog {

    private final JdbcTemplate jdbc;

    public JdbcSearchLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean usedSince(Kind kind, String sourceKey, Instant since) {
        Boolean found = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM collect_search_log
                               WHERE kind = ? AND source_key = ? AND executed_at >= ?)
                """, Boolean.class, kind.dbValue, sourceKey, Timestamp.from(since));
        return Boolean.TRUE.equals(found);
    }

    @Override
    public void record(Kind kind, String sourceKey, int unitsUsed, int resultCount, int savedCount) {
        jdbc.update("""
                INSERT INTO collect_search_log (kind, source_key, units_used, result_count, saved_count)
                VALUES (?, ?, ?, ?, ?)
                """, kind.dbValue, sourceKey, unitsUsed, resultCount, savedCount);
    }
}
