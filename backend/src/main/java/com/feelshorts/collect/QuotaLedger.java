package com.feelshorts.collect;

/** 하루 쿼터 장부. 호출 전에 예약하고, 한도를 넘기게 되면 거절한다. */
public interface QuotaLedger {

    /** 오늘 예산 안에서 cost 유닛을 쓸 수 있으면 예약하고 true, 아니면 아무것도 바꾸지 않고 false. */
    boolean tryReserve(int cost);

    /** 오늘 이미 쓴(예약한) 유닛. */
    int usedToday();

    /** 오늘 남은 예산. */
    int remainingToday();

    /** 지금 장부가 쓰는 날짜(태평양 시간 기준). 호출을 예약한 날짜를 기억해 두었다가 소진 처리에 넘긴다. */
    java.time.LocalDate currentDay();

    /** 그 날짜의 사용량을 일일 한도로 채워 더 호출하지 않게 한다. 자정을 넘겨 도착한 이전 날짜의 응답이 새 날짜를 막지 않는다. */
    void markExhausted(java.time.LocalDate day);

    /** YouTube 가 쿼터 소진을 알려 오면 오늘 사용량을 일일 한도로 채워 더 호출하지 않게 한다. */
    default void markExhaustedToday() {
        markExhausted(currentDay());
    }
}
