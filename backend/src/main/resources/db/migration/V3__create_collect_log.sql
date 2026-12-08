-- 수집 배치의 쿼터 장부와 검색 이력. (V2 는 feature/tag-videos 의 태깅 재처리 큐가 쓴다. 병합 순서는 보고서 참고)
--
-- YouTube Data API 쿼터는 하루 10,000유닛이고 태평양 시간(America/Los_Angeles) 자정에 초기화된다.
-- 재시작하거나 배치가 겹쳐도 한도를 넘지 않도록 사용량을 DB 에 기록한다.
CREATE TABLE collect_quota_usage (
    usage_date  DATE        PRIMARY KEY,                -- 태평양 시간 기준 날짜
    units       INTEGER     NOT NULL DEFAULT 0 CHECK (units >= 0),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- "같은 검색을 반복하지 않는다" (HANDOVER 주의할 점). 검색어·재생목록을 언제 얼마나 썼는지 남긴다.
CREATE TABLE collect_search_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind          VARCHAR(16)  NOT NULL CHECK (kind IN ('search', 'playlist')),
    source_key    TEXT         NOT NULL,                -- 검색어 또는 재생목록 id
    executed_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    units_used    INTEGER      NOT NULL,
    result_count  INTEGER      NOT NULL,                -- API 가 돌려준 후보 수
    saved_count   INTEGER      NOT NULL DEFAULT 0       -- 이 소스에서 나와 저장된 영상 수
);

CREATE INDEX idx_collect_search_log_source ON collect_search_log (kind, source_key, executed_at DESC);
