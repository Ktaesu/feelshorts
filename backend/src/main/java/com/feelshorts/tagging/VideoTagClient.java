package com.feelshorts.tagging;

/**
 * 영상 한 개를 태깅하는 호출부. 구현은 응답 본문(8-3 JSON 문자열)만 돌려주고 재시도·파싱은 하지 않는다.
 * 테스트에서는 이 인터페이스를 가짜로 바꾼다. 실패는 {@link TagCallException} 으로 알린다.
 */
public interface VideoTagClient {

    /** @return 모델이 낸 JSON 텍스트. 모델이 아무 것도 내지 않았으면 빈 문자열 (파서가 규칙 위반으로 처리한다) */
    String requestTags(TagRequest request) throws TagCallException;
}
