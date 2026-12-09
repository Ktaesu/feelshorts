package com.feelshorts.collect;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * collect_quota_usage 에 쿼터를 기록한다. 예약은 한 문장(upsert + 조건)이라 배치가 겹쳐도 예산을 넘지 않는다.
 * 날짜는 YouTube 쿼터 초기화 기준인 태평양 시간으로 센다.
 */
@Component
public class JdbcQuotaLedger implements QuotaLedger {

    static final ZoneId QUOTA_ZONE = ZoneId.of("America/Los_Angeles");

    private final JdbcTemplate jdbc;
    private final CollectProperties.Quota quota;
    private final Clock clock;

    public JdbcQuotaLedger(JdbcTemplate jdbc, CollectProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.quota = props.quota();
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(QUOTA_ZONE));
    }

    @Override
    public boolean tryReserve(int cost) {
        if (cost > quota.dailyBudget()) {
            return false;
        }
        List<Integer> rows = jdbc.queryForList("""
                INSERT INTO collect_quota_usage (usage_date, units) VALUES (?, ?)
                ON CONFLICT (usage_date) DO UPDATE
                    SET units = collect_quota_usage.units + EXCLUDED.units, updated_at = now()
                    WHERE collect_quota_usage.units + EXCLUDED.units <= ?
                RETURNING units
                """, Integer.class, today(), cost, quota.dailyBudget());
        return !rows.isEmpty();
    }

    @Override
    public int usedToday() {
        List<Integer> rows = jdbc.queryForList(
                "SELECT units FROM collect_quota_usage WHERE usage_date = ?", Integer.class, today());
        return rows.isEmpty() ? 0 : rows.get(0);
    }

    @Override
    public int remainingToday() {
        return Math.max(0, quota.dailyBudget() - usedToday());
    }

    @Override
    public java.time.LocalDate currentDay() {
        return today();
    }

    @Override
    public void markExhausted(java.time.LocalDate day) {
        jdbc.update("""
                INSERT INTO collect_quota_usage (usage_date, units) VALUES (?, ?)
                ON CONFLICT (usage_date) DO UPDATE
                    SET units = GREATEST(collect_quota_usage.units, EXCLUDED.units), updated_at = now()
                """, day, quota.dailyLimit());
    }
}
