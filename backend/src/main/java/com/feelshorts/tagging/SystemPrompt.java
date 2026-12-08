package com.feelshorts.tagging;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 태깅 시스템 프롬프트 (docs/tag-guide.md 8-2). 코드에 박지 않고 리소스 파일에서 읽는다. 없으면 기동 시점에 실패한다.
 * 기준표(8-2)를 고치면 {@value #RESOURCE} 도 같이 고친다.
 */
@Component
public class SystemPrompt {

    public static final String RESOURCE = "prompts/tagging-system-prompt.txt";

    private final String text;

    public SystemPrompt() {
        try (var in = new ClassPathResource(RESOURCE).getInputStream()) {
            this.text = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("시스템 프롬프트 리소스를 읽을 수 없음: " + RESOURCE, e);
        }
        if (text.isEmpty()) {
            throw new IllegalStateException("시스템 프롬프트 리소스가 비어 있음: " + RESOURCE);
        }
    }

    public String text() {
        return text;
    }
}
