package com.feelshorts.collect;

import java.time.Duration;

/** 재시도 대기. 테스트에서 실제로 기다리지 않도록 분리했다. */
@FunctionalInterface
public interface CollectSleeper {

    void sleep(Duration duration) throws InterruptedException;
}
