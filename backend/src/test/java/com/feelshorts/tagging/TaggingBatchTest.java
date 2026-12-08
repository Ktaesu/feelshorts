package com.feelshorts.tagging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class TaggingBatchTest {

    private static TaggingProperties withKey(String apiKey) {
        TaggingProperties base = TagResponses.props(false);
        return new TaggingProperties(true, base.batchSize(), base.model(), false, base.autoApproveThreshold(),
                base.reviewAlwaysFormats(), base.schedule(), base.retry(),
                new TaggingProperties.Gemini(apiKey, "http://localhost:0", Duration.ofSeconds(1), Duration.ofSeconds(1)),
                base.excludeKeywords(), base.queue());
    }

    @Test
    void failsFastWhenEnabledWithoutApiKey() {
        assertThatThrownBy(() -> new TaggingBatch(null, withKey("")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("GEMINI_API_KEY");
        assertThatThrownBy(() -> new TaggingBatch(null, withKey(null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void defaultsAreOffAndSafe() {
        // @DefaultValue 가 적용된 기본 설정: 꺼짐, 자동 승인 꺼짐, 재시도 5회와 5·15·30·60초
        var binder = new org.springframework.boot.context.properties.bind.Binder(
                new org.springframework.boot.context.properties.source.MapConfigurationPropertySource());
        TaggingProperties p = binder.bind("feelshorts.tagging",
                org.springframework.boot.context.properties.bind.Bindable.of(TaggingProperties.class))
                .orElseGet(() -> binder.bindOrCreate("feelshorts.tagging", TaggingProperties.class));
        assertThat(p.enabled()).isFalse();
        assertThat(p.autoApproveEnabled()).isFalse();
        assertThat(p.model()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(p.retry().maxAttempts()).isEqualTo(5);
        assertThat(p.retry().backoff()).containsExactly(
                Duration.ofSeconds(5), Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60));
        assertThat(p.reviewAlwaysFormats()).isEqualTo(List.of("음악"));
        assertThat(p.gemini().hasApiKey()).isFalse();
    }
}
