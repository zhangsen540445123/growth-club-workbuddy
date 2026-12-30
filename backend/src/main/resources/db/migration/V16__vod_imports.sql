CREATE TABLE gcw_vod_environment (
  id INT NOT NULL PRIMARY KEY,
  environment VARCHAR(8) NOT NULL,
  app_id VARCHAR(64) NOT NULL,
  operations_paused TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;

CREATE TABLE gcw_vod_assets (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
  environment VARCHAR(8) NOT NULL,
  app_id VARCHAR(64) NOT NULL,
  owner_id VARCHAR(160) NOT NULL,
  category_id VARCHAR(64) NOT NULL,
  template_group_id VARCHAR(64) NOT NULL,
  name VARCHAR(255) NOT NULL,
  meeting_record_id VARCHAR(128) NOT NULL,
  record_file_id VARCHAR(128) NOT NULL,
  video_id VARCHAR(64) NULL,
  state VARCHAR(24) NOT NULL DEFAULT 'IMPORTING',
  active_source_key TINYINT GENERATED ALWAYS AS (CASE WHEN state='DELETED' THEN NULL ELSE 1 END) STORED,
  duration_seconds DOUBLE NULL,
  width INT NULL,
  height INT NULL,
  size_bytes BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_vod_source(environment,meeting_record_id,record_file_id,active_source_key),
  UNIQUE KEY uk_vod_video(environment,video_id),
  KEY idx_vod_assets(environment,state,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_video_imports (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
  asset_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  environment VARCHAR(8) NOT NULL,
  storage_location_id VARCHAR(64) NOT NULL,
  state VARCHAR(24) NOT NULL DEFAULT 'QUEUED',
  resume_state VARCHAR(24) NULL,
  version INT NOT NULL DEFAULT 0,
  downloaded_bytes BIGINT NOT NULL DEFAULT 0,
  uploaded_bytes BIGINT NOT NULL DEFAULT 0,
  expected_bytes BIGINT NOT NULL,
  reserved_bytes BIGINT NOT NULL,
  source_validator VARCHAR(512) NULL,
  sha256 CHAR(64) NULL,
  upload_id VARCHAR(256) NULL,
  reference_id VARCHAR(96) NOT NULL,
  retry_count INT NOT NULL DEFAULT 0,
  next_attempt_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  lease_token CHAR(36) NULL,
  lease_until DATETIME(3) NULL,
  processing_started_at DATETIME(3) NULL,
  ready_at DATETIME(3) NULL,
  cleaned_at DATETIME(3) NULL,
  error_code VARCHAR(80) NULL,
  error_message VARCHAR(255) NULL,
  transcript_state VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  transcript_error VARCHAR(255) NULL,
  transcript_bytes BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_import_asset(asset_id),
  UNIQUE KEY uk_import_reference(reference_id),
  KEY idx_import_work(environment,state,next_attempt_at,lease_until),
  CONSTRAINT fk_import_asset FOREIGN KEY(asset_id) REFERENCES gcw_vod_assets(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_vod_parts (
  import_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  part_number INT NOT NULL,
  etag VARCHAR(128) NOT NULL,
  size_bytes BIGINT NOT NULL,
  PRIMARY KEY(import_id,part_number),
  CONSTRAINT fk_vod_part_import FOREIGN KEY(import_id) REFERENCES gcw_video_imports(id)
) ENGINE=InnoDB;

CREATE TABLE gcw_vod_events (
  event_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
  video_id VARCHAR(64) NOT NULL,
  event_type VARCHAR(80) NOT NULL,
  environment VARCHAR(8) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;

ALTER TABLE gcw_courses
  ADD COLUMN vod_asset_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  ADD COLUMN vod_download_allowed TINYINT NOT NULL DEFAULT 0,
  ADD KEY idx_course_vod(vod_asset_id),
  ADD CONSTRAINT fk_course_vod FOREIGN KEY(vod_asset_id) REFERENCES gcw_vod_assets(id);
