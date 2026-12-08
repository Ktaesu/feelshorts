package com.feelshorts.collect;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** 어떤 검색어·재생목록을 언제 썼는지 기록한다. 같은 검색을 쿨다운 안에 반복하지 않는다. */
public interface SearchLog {

    enum Kind {
        SEARCH("search"), PLAYLIST("playlist");

        final String dbValue;

        Kind(String dbValue) {
            this.dbValue = dbValue;
        }
    }

    /** since 이후에 같은 소스를 쓴 적이 있으면 true. */
    boolean usedSince(Kind kind, String sourceKey, Instant since);

    void record(Kind kind, String sourceKey, int unitsUsed, int resultCount, int savedCount);

    default boolean usedWithin(Kind kind, String sourceKey, Duration window, Clock clock) {
        return usedSince(kind, sourceKey, clock.instant().minus(window));
    }
}
