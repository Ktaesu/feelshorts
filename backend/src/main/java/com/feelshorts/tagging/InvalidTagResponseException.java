package com.feelshorts.tagging;

import java.util.List;

/** 응답이 JSON 이 아니거나 8-3·8-4 의 규칙을 어겼다 (8-4 8번: 버리고 재시도 1회). 위반 사유는 한 번에 모아서 담는다. */
public class InvalidTagResponseException extends Exception {

    private final List<String> violations;

    public InvalidTagResponseException(List<String> violations) {
        super(String.join("; ", violations));
        this.violations = List.copyOf(violations);
    }

    public List<String> violations() {
        return violations;
    }
}
