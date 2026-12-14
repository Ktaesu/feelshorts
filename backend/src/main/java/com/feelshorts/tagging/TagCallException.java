package com.feelshorts.tagging;

/** Gemini 호출 실패. 종류에 따라 배치가 다르게 다룬다. 메시지에는 비밀값(API 키)을 넣지 않는다. */
public class TagCallException extends RuntimeException {

    public enum Kind {
        /** 일시 오류 (429, 5xx, 타임아웃, 네트워크). 백오프로 재시도하고, 끝내 실패하면 재처리 큐로 간다. */
        RETRYABLE,
        /** 재시도해도 소용없는 영상별 오류 (예: 400 비공개·삭제된 영상). 바로 재처리 큐로 간다. */
        PERMANENT,
        /**
         * 키 단서 없는 403 (프로젝트·계정·영상 어느 쪽 거부인지 알 수 없음). 영상 상태(tag_attempts, is_available)를 바꾸지 않고
         * 이번 배치에서만 건너뛴다. 연속으로 나오면 배치를 멈춘다.
         */
        FORBIDDEN,
        /** 설정·인증 문제 (키 없음, 401/403) 또는 중단. 모든 영상에 해당하므로 영상을 실패 처리하지 않고 배치를 멈춘다. */
        FATAL
    }

    private final Kind kind;

    public TagCallException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public TagCallException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
