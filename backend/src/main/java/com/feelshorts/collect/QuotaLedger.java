package com.feelshorts.collect;

/** 하루 쿼터 장부. 호출 전에 예약하고, 한도를 넘기게 되면 거절한다. */
public interface QuotaLedger {

    /** 오늘 예산 안에서 cost 유닛을 쓸 수 있으면 예약하고 true, 아니면 아무것도 바꾸지 않고 false. */
    boolean tryReserve(int cost);

    /** 오늘 이미 쓴(예약한) 유닛. */
    int usedToday();

    /** 오늘 남은 예산. */
    int remainingToday();

    /** YouTube 가 쿼터 소진을 알려 오면 오늘 사용량을 일일 한도로 채워 더 호출하지 않게 한다. */
    void markExhaustedToday();
}
