package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.common.ExcludeKeywordMatcher;
import com.feelshorts.common.TestKeywords;
import org.junit.jupiter.api.Test;

/** 8-4 10번 키워드 규칙 (테스트 설정: 게임 롤·LCK, 팬덤 직캠·비하인드, 정치 국회). */
class TaggingExcludeKeywordsTest {

    private final ExcludeKeywordMatcher detector = TestKeywords.matcher();

    @Test
    void matchesTitleOrChannel() {
        assertThat(detector.matches("롤 하이라이트 모음", "아무 채널")).isTrue();
        assertThat(detector.matches("평범한 제목", "LCK 공식")).isTrue();
        assertThat(detector.matches("그룹 무대 직캠", null)).isTrue();
        assertThat(detector.matches("국회 앞에서", "뉴스")).isTrue();
    }

    @Test
    void ignoresCaseAndSpaces() {
        assertThat(detector.matches("lck 하이라이트")).isTrue();
        assertThat(detector.matches("비 하 인 드 영상")).isTrue();
    }

    @Test
    void noMatchOnOrdinaryVideos() {
        assertThat(detector.matches("번아웃은 게으름이 아니에요", "마음 채널")).isFalse();
        assertThat(detector.matches(null, null)).isFalse();
        assertThat(detector.matches()).isFalse();
    }
}
