-- videos 초안. 기준: docs/tag-guide.md 1-2(축과 필드), 5, 6-4, 7-5, 8-3, 8-4.
-- 수집만 되고 아직 태깅 전인 영상도 있으므로 태깅 결과 컬럼은 NULL 을 허용한다 (tagged_at IS NULL = 태깅 전).
-- DB 제약은 "값 목록"과 "개수"까지만 건다. 필드 간 규칙(학습은 공부 주제 필수 등, 8-4 8번)은
-- 위반 응답도 pending 으로 저장해야 하므로 코드에서 검증한다.

CREATE TABLE videos (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    -- 수집 정보
    youtube_id           VARCHAR(32)  NOT NULL,
    title                TEXT         NOT NULL,
    channel              VARCHAR(255),
    duration             INTEGER,                        -- 초 단위
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- 태그 (8-3 응답 형식)
    role                 VARCHAR(16),                    -- 역할 1순위. 제외 판정이면 NULL
    secondary_role       VARCHAR(16),                    -- 차선 역할 (평가용, 0~1개)
    topics               TEXT[]       NOT NULL DEFAULT '{}',  -- 공부/관계/가족/번아웃, 0~3개
    topic_confidences    JSONB        NOT NULL DEFAULT '{}'::jsonb, -- {"번아웃":0.85}
    format               VARCHAR(16),                    -- 영상당 정확히 1개 (제외 영상도 채움)
    keywords             TEXT[]       NOT NULL DEFAULT '{}',  -- 시험명·과목·관심사, 0~3개
    flow_stage           VARCHAR(8),                     -- 시작/집중/실천 (공부 관련만), 그 외 NULL
    role_confidence      NUMERIC(3,2),
    confidence           NUMERIC(3,2),                   -- 영상 전체 = min(role, topics) (8-4 1번)
    evidence             TEXT[]       NOT NULL DEFAULT '{}',  -- 인용 근거 0~5개
    tag_reason           TEXT,                           -- 응답의 reason

    -- 스위치 (5장, 7-5)
    unsafe               BOOLEAN      NOT NULL DEFAULT FALSE,
    unsafe_reasons       SMALLINT[]   NOT NULL DEFAULT '{}',  -- 5-1 항목 번호
    needs_review         BOOLEAN      NOT NULL DEFAULT FALSE,
    needs_review_reasons SMALLINT[]   NOT NULL DEFAULT '{}',  -- 5-2 항목 번호
    is_promotional       BOOLEAN      NOT NULL DEFAULT FALSE,
    excluded             BOOLEAN      NOT NULL DEFAULT FALSE, -- 모델의 exclude 판정 (삭제하지 않고 보존)
    exclude_reason       TEXT,
    exclude_candidate    BOOLEAN      NOT NULL DEFAULT FALSE, -- 수집 단계 키워드 규칙 (8-4 10번)

    -- 검수 (6-4)
    review_status        VARCHAR(16)  NOT NULL DEFAULT 'pending',

    -- 상태
    tagged_at            TIMESTAMPTZ,
    last_checked_at      TIMESTAMPTZ,                    -- 삭제·비공개 확인 배치가 마지막으로 본 시각
    is_available         BOOLEAN      NOT NULL DEFAULT TRUE,

    CONSTRAINT uq_videos_youtube_id UNIQUE (youtube_id),
    CONSTRAINT ck_videos_role CHECK (role IN ('눈물','위로','힐링','웃음','동기부여','학습')),
    CONSTRAINT ck_videos_secondary_role CHECK (secondary_role IN ('눈물','위로','힐링','웃음','동기부여','학습')),
    CONSTRAINT ck_videos_format CHECK (format IN ('드라마','예능','아이돌','애니메이션','음악','동물','강연·토크','기타')),
    CONSTRAINT ck_videos_flow_stage CHECK (flow_stage IN ('시작','집중','실천')),
    CONSTRAINT ck_videos_review_status CHECK (review_status IN ('auto','pending','approved','rejected')),
    CONSTRAINT ck_videos_topics CHECK (topics <@ ARRAY['공부','관계','가족','번아웃']::TEXT[] AND cardinality(topics) <= 3),
    CONSTRAINT ck_videos_keywords CHECK (cardinality(keywords) <= 3),
    CONSTRAINT ck_videos_evidence CHECK (cardinality(evidence) <= 5),
    CONSTRAINT ck_videos_role_conf CHECK (role_confidence BETWEEN 0 AND 1),
    CONSTRAINT ck_videos_conf CHECK (confidence BETWEEN 0 AND 1),
    CONSTRAINT ck_videos_secondary_differs CHECK (secondary_role IS NULL OR secondary_role IS DISTINCT FROM role)
);

-- 배열 컬럼: 주제·키워드로 찾기 (topics @> ARRAY['공부'], keywords && ARRAY['정처기'])
CREATE INDEX idx_videos_topics_gin   ON videos USING GIN (topics);
CREATE INDEX idx_videos_keywords_gin ON videos USING GIN (keywords);

-- 검수 큐: 상태별 최신순
CREATE INDEX idx_videos_review_queue ON videos (review_status, created_at DESC);

-- 피드 조회: 승인(approved/auto)되었고 안전하며 볼 수 있는 영상만 (unsafe 는 승인돼도 제외, 5-1)
CREATE INDEX idx_videos_feed ON videos (role, flow_stage)
    WHERE review_status IN ('approved','auto') AND NOT unsafe AND NOT excluded AND is_available;

-- 갱신 배치: 오래 확인하지 않은 순
CREATE INDEX idx_videos_last_checked ON videos (last_checked_at NULLS FIRST);
