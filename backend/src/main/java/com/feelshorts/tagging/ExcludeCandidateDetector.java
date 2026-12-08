package com.feelshorts.tagging;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * 8-4 10번: 제목·채널명(·설명)에 제외 후보 키워드가 하나라도 있으면 true. 모델 호출과 별개이고, 키워드는 설정에서 온다.
 * 띄어쓰기와 대소문자는 무시하고 비교한다 ("리그 오브 레전드" = "리그오브레전드", "lck" = "LCK").
 */
@Component
public class ExcludeCandidateDetector {

    private final List<String> keywords;

    public ExcludeCandidateDetector(TaggingProperties props) {
        this.keywords = props.excludeKeywords().all().stream()
                .map(ExcludeCandidateDetector::normalize)
                .filter(k -> !k.isEmpty())
                .toList();
    }

    public boolean matches(String... texts) {
        for (String text : texts) {
            if (text == null) continue;
            String normalized = normalize(text);
            for (String keyword : keywords) {
                if (normalized.contains(keyword)) return true;
            }
        }
        return false;
    }

    private static String normalize(String s) {
        return s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
