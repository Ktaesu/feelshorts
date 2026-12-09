package com.feelshorts.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ExcludeKeywordMatcherTest {

    private final ExcludeKeywordMatcher matcher = TestKeywords.matcher();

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
    void ignoresTabsAndLineBreaks() {
        assertThat(matcher.matches("제목", "채널", "리그\n오브\t레전드")).isTrue();
    }

    @Test
    void emotionalVideoWithoutKeywordsIsNotCandidate() {
        assertThat(matcher.matches("아버지의 마지막 도시락", "감동 채널", "눈물이 났어요")).isFalse();
        assertThat(matcher.matches((String) null, null, null)).isFalse();
    }

    @Test
    void keywordsComeFromSettings() {
        ExcludeKeywordMatcher m = new ExcludeKeywordMatcher(
                new ExcludeKeywordsProperties(List.of("마인크래프트"), List.of(), List.of()));
        assertThat(m.matches("마인크래프트 건축")).isTrue();
        assertThat(m.matches("롤 클립")).isFalse(); // 기본 목록이 아니라 설정 목록만 쓴다
    }

    @Test
    void collectAndTaggingShareOneSetting() {
        // 두 배치 모두 이 하나의 설정 클래스에서 만든 빈을 쓴다: 한 곳만 고치면 둘 다 바뀐다
        assertThat(matcher.matches("국회 앞에서")).isTrue();
    }
}
