package com.feelshorts.video;

import java.util.Locale;
import java.util.Optional;

/**
 * 검수 화면의 탭. 영상 하나는 한 탭에만 나온다.
 * 검수 대기(pending) 영상은 제외 후보 > 위험·검수필요 > 일반 대기 순으로 먼저 걸리는 탭에 들어간다.
 */
public enum ReviewTab {
    PENDING, EXCLUDE, RISK, APPROVED, REJECTED;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ReviewTab> parse(String key) {
        if (key == null) {
            return Optional.empty();
        }
        for (ReviewTab tab : values()) {
            if (tab.key().equals(key)) {
                return Optional.of(tab);
            }
        }
        return Optional.empty();
    }
}
