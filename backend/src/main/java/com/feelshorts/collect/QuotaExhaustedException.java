package com.feelshorts.collect;

/** 오늘 쿼터 예산을 다 썼거나 YouTube 가 쿼터 소진을 알려 왔다. 이번 실행을 멈춘다. */
public class QuotaExhaustedException extends RuntimeException {

    public QuotaExhaustedException(String message) {
        super(message);
    }
}
