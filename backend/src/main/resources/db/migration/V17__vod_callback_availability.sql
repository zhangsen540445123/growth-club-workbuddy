ALTER TABLE gcw_vod_events
  ADD COLUMN event_time VARCHAR(40) NULL,
  ADD COLUMN event_status VARCHAR(16) NULL,
  ADD COLUMN summary JSON NULL;

ALTER TABLE gcw_vod_assets
  DROP INDEX uk_vod_source,
  DROP COLUMN active_source_key,
  ADD COLUMN active_source_key TINYINT GENERATED ALWAYS AS (CASE WHEN state IN ('DELETED','CLOUD_DELETED') THEN NULL ELSE 1 END) STORED,
  ADD UNIQUE KEY uk_vod_source(environment,meeting_record_id,record_file_id,active_source_key),
  ADD COLUMN unavailable_reason VARCHAR(255) NULL,
  ADD COLUMN cloud_checked_at DATETIME(3) NULL,
  ADD COLUMN next_check_at DATETIME(3) NULL,
  ADD COLUMN missing_since DATETIME(3) NULL,
  ADD COLUMN check_version INT NOT NULL DEFAULT 0,
  ADD KEY idx_vod_check(environment,next_check_at);

ALTER TABLE gcw_video_imports
  ADD COLUMN transcode_completed_at DATETIME(3) NULL,
  ADD COLUMN transcode_verified_attempts INT NOT NULL DEFAULT 0;

UPDATE gcw_vod_assets SET next_check_at=NOW(3) WHERE state='READY';
