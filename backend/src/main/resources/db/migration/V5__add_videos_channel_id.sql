-- 채널당 최대 개수 상한을 YouTube 채널 id 로 집계하기 위한 컬럼.
-- 기존 channel 컬럼에는 채널 이름만 있어 이름이 같은 다른 채널과 섞였다.
-- 기존 행은 채널 id 를 모르므로 NULL 로 둔다 (수집 배치가 새로 넣는 행부터 채운다).
ALTER TABLE videos ADD COLUMN channel_id VARCHAR(64);

CREATE INDEX idx_videos_channel_id ON videos (channel_id);
