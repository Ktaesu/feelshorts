package com.feelshorts.tagging;

import java.math.BigDecimal;
import java.util.List;

/** docs/tag-guide.md 1-2, 8-3 의 허용 값 목록과 확신도 기준선. V1 의 CHECK 제약과 같은 목록이다. */
public final class TagVocabulary {

    private TagVocabulary() {
    }

    public static final List<String> ROLES = List.of("눈물", "위로", "힐링", "웃음", "동기부여", "학습");
    public static final List<String> TOPICS = List.of("공부", "관계", "가족", "번아웃");
    public static final List<String> FORMATS =
            List.of("드라마", "예능", "아이돌", "애니메이션", "음악", "동물", "강연·토크", "기타");
    public static final List<String> FLOW_STAGES = List.of("시작", "집중", "실천");

    public static final String ROLE_STUDY = "학습";
    public static final String ROLE_MOTIVATION = "동기부여";
    public static final String TOPIC_STUDY = "공부";
    public static final String STAGE_FOCUS = "집중";

    public static final int MAX_TOPICS = 3;
    public static final int MAX_KEYWORDS = 3;
    public static final int MAX_EVIDENCE = 5;

    /** 5-1 항목 번호 1~5, 5-2 항목 번호 1~2. */
    public static final int UNSAFE_REASON_MAX = 5;
    public static final int NEEDS_REVIEW_REASON_MAX = 2;

    /** 6-1: 주제 확신도가 이 값 미만이면 태그를 붙이지 않는다. 역할 확신도(영상 전체)가 이 값 미만이면 폐기한다. */
    public static final BigDecimal MIN_CONFIDENCE = new BigDecimal("0.50");

    public static final String STATUS_AUTO = "auto";
    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_REJECTED = "rejected";
}
