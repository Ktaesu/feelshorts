-- 검수에서 사람이 태그를 고칠 때, 고치기 전 AI 판정을 한 번만 보존한다 (정확도 측정·프롬프트 예시 개선용).
-- NULL = 아직 사람이 고친 적 없음.
ALTER TABLE videos ADD COLUMN tag_original JSONB;
