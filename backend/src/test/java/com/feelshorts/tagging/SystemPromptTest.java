package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 시스템 프롬프트는 코드가 아니라 리소스 파일(8-2)에서 읽는다. */
class SystemPromptTest {

    @Test
    void loadsTheTagGuidePromptFromTheResourceFile() {
        String text = new SystemPrompt().text();
        assertThat(text).startsWith("너는 한국어 유튜브 쇼츠를");
        assertThat(text).contains("# 2. unsafe (최우선)").contains("# 3. 제외").contains("# 11. 출력");
        assertThat(text).doesNotContain("````"); // 문서의 코드 울타리가 섞이지 않았다
    }

    @Test
    void promptMentionsEveryAllowedValueSoParserAndPromptStayInSync() {
        String text = new SystemPrompt().text();
        TagVocabulary.ROLES.forEach(v -> assertThat(text).contains(v));
        TagVocabulary.TOPICS.forEach(v -> assertThat(text).contains(v));
        TagVocabulary.FORMATS.forEach(v -> assertThat(text).contains(v));
        TagVocabulary.FLOW_STAGES.forEach(v -> assertThat(text).contains(v));
    }
}
