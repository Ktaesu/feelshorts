package com.feelshorts.collect;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExcludeKeywordMatcherTest {

    private final ExcludeKeywordMatcher matcher = new ExcludeKeywordMatcher(TestProps.defaults());

    @Test
    void matchesGameFandomPoliticsKeywordsInAnyField() {
        assertThat(matcher.matches("페이커 롤 플레이", "채널", "")).isTrue();            // 게임: 제목
        assertThat(matcher.matches("제목", "아이돌 직캠 모음", "")).isTrue();            // 팬덤: 채널명
        assertThat(matcher.matches("제목", "채널", "오늘 대통령 발언")).isTrue();        // 정치: 설명
    }

    @Test
    void ignoresSpacesAndCase() {
        assertThat(matcher.matches("리그 오브 레전드 하이라이트")).isTrue();
        assertThat(matcher.matches("lck 결승")).isTrue();
    }

    @Test
    void emotionalVideoWithoutKeywordsIsNotCandidate() {
        assertThat(matcher.matches("아버지의 마지막 도시락", "감동 채널", "눈물이 났어요")).isFalse();
        assertThat(matcher.matches((String) null, null, null)).isFalse();
    }

    @Test
    void keywordsComeFromSettings() {
        CollectProperties custom = new CollectProperties(false, false, "", "", "", "", "KR", "ko",
                List.of(), List.of(), 1, 1, 0, 3,
                new CollectProperties.Quota(10_000, 8000, 100, 1),
                new CollectProperties.Retry(List.of(Duration.ofSeconds(1)), Duration.ofSeconds(1), Duration.ofSeconds(1)),
                new CollectProperties.Filter(8, 180, 60, 0, 0, 0, 0),
                new CollectProperties.ExcludeKeywords(List.of("마인크래프트"), List.of(), List.of()));
        ExcludeKeywordMatcher m = new ExcludeKeywordMatcher(custom);
        assertThat(m.matches("마인크래프트 건축")).isTrue();
        assertThat(m.matches("롤 클립")).isFalse(); // 기본 목록이 아니라 설정 목록만 쓴다
    }
}
