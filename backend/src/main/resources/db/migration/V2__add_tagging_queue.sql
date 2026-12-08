-- Gemini 태깅 배치의 재처리 큐. 별도 테이블 없이 videos 의 상태 컬럼으로 둔다.
--   태깅 대상 = tagged_at IS NULL AND is_available (영상마다 한 번만 태깅, tagged_at 이 표시)
--   호출이 끝내 실패한 영상은 tagged_at 을 NULL 로 둔 채 아래 컬럼만 갱신하고, 다음 배치에서 다시 시도한다.
--   (그동안 review_status 는 기본값 pending 그대로다.)
ALTER TABLE videos
    ADD COLUMN tag_attempts   INTEGER     NOT NULL DEFAULT 0,  -- 호출 실패로 큐에 들어간 횟수 (배치 단위)
    ADD COLUMN tag_failed_at  TIMESTAMPTZ,                     -- 마지막으로 큐에 들어간 시각. NULL = 아직 실패한 적 없음
    ADD COLUMN tag_last_error TEXT,                            -- 마지막 실패 사유 (비밀값 없이 상태 코드·요약만)
    ADD COLUMN tag_model      VARCHAR(64);                     -- 태깅에 쓴 모델 이름 (설정값이라 바뀔 수 있어 기록)

-- 태깅 대상 조회: 실패한 적 없는 영상 먼저, 그다음 오래전에 실패한 순 (계속 실패하는 영상이 앞을 막지 않게)
CREATE INDEX idx_videos_tag_queue ON videos (tag_failed_at NULLS FIRST, created_at, id)
    WHERE tagged_at IS NULL AND is_available;
