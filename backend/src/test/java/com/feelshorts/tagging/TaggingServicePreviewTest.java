package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 규칙 위반 응답 미리보기: 줄바꿈·탭을 한 줄로 정리하고 길이를 자른다. */
class TaggingServicePreviewTest {

    @Test
    void collapsesNewlinesAndTabsIntoSingleSpaces() {
        String multiLine = "{\n\t\"a\": 1,\r\n  \"b\": 2\n}";
        assertThat(TaggingService.preview(multiLine)).isEqualTo("{ \"a\": 1, \"b\": 2 }");
    }

    @Test
    void truncatesLongResponsesAndHandlesNull() {
        assertThat(TaggingService.preview("x".repeat(700))).hasSize(601).endsWith("…");
        assertThat(TaggingService.preview(null)).isEqualTo("(없음)");
    }
}
