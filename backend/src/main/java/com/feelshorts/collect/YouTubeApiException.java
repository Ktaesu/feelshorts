package com.feelshorts.collect;

/** YouTube API 호출 실패. 메시지에는 상태 코드와 요약만 넣는다 (API 키가 들어가면 안 된다). */
public class YouTubeApiException extends RuntimeException {

    private final int status;

    public YouTubeApiException(String message, int status) {
        super(message);
        this.status = status;
    }

    public YouTubeApiException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    /** HTTP 상태 코드. 네트워크 오류 등 응답이 없으면 0. */
    public int status() {
        return status;
    }
}
