package com.feelshorts.common;

import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 8-4 10번 제외 후보 키워드 (feelshorts.exclude-keywords.*). 수집 배치와 태깅 배치가 이 설정 하나를 함께 읽는다.
 * 초기값은 application.yml 에 있고, 코드 수정 없이 거기서 바꾼다. 비교 방식(띄어쓰기·대소문자 무시)은 {@link ExcludeKeywordMatcher}.
 */
@ConfigurationProperties("feelshorts.exclude-keywords")
public record ExcludeKeywordsProperties(
        @DefaultValue List<String> game,
        @DefaultValue List<String> fandom,
        @DefaultValue List<String> politics) {

    public List<String> all() {
        return Stream.of(game, fandom, politics).flatMap(List::stream).toList();
    }
}
