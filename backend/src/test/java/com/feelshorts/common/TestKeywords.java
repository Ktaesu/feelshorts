package com.feelshorts.common;

import java.util.List;

/** 테스트용 제외 키워드. 수집·태깅 테스트가 같은 목록을 쓴다 (운영 초기값은 application.yml). */
public final class TestKeywords {

    private TestKeywords() {
    }

    public static ExcludeKeywordsProperties props() {
        return new ExcludeKeywordsProperties(
                List.of("롤", "리그오브레전드", "LCK"), List.of("직캠", "비하인드"), List.of("대통령", "탄핵", "국회"));
    }

    public static ExcludeKeywordMatcher matcher() {
        return new ExcludeKeywordMatcher(props());
    }
}
