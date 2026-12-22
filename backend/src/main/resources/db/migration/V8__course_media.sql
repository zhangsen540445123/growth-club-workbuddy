ALTER TABLE gcw_file_blobs
  ADD COLUMN storage_location_id VARCHAR(64) NOT NULL DEFAULT 'legacy-upload';
ALTER TABLE gcw_files
  DROP CHECK chk_file_visibility,
  MODIFY COLUMN owner_user_id VARCHAR(160) NOT NULL,
  ADD CONSTRAINT chk_file_visibility CHECK (visibility IN ('public','private','course'));

CREATE TABLE gcw_media_control (
  id INT NOT NULL PRIMARY KEY,
  paused TINYINT NOT NULL DEFAULT 0,
  restore_token VARCHAR(64) NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;
INSERT INTO gcw_media_control(id) VALUES(1);

CREATE TABLE gcw_media_assets (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  owner_id VARCHAR(160) NOT NULL,
  file_id BIGINT NOT NULL,
  status VARCHAR(24) NOT NULL,
  original_name VARCHAR(255) NOT NULL,
  duration_seconds DOUBLE NOT NULL,
  width INT NOT NULL,
  height INT NOT NULL,
  video_codec VARCHAR(32) NOT NULL,
  audio_codec VARCHAR(32) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_media_file(file_id),
  KEY idx_media_owner(owner_id,created_at),
  CONSTRAINT fk_media_file FOREIGN KEY(file_id) REFERENCES gcw_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE gcw_courses
  ADD COLUMN source_type VARCHAR(24) NOT NULL DEFAULT 'EXTERNAL',
  ADD COLUMN media_asset_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  ADD KEY idx_course_media(media_asset_id),
  ADD CONSTRAINT fk_course_media FOREIGN KEY(media_asset_id) REFERENCES gcw_media_assets(id);

CREATE TABLE gcw_media_uploads (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  owner_id VARCHAR(160) NOT NULL,
  request_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  original_name VARCHAR(255) NOT NULL,
  expected_size BIGINT NOT NULL,
  expected_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  chunk_size INT NOT NULL,
  part_count INT NOT NULL,
  storage_location_id VARCHAR(64) NOT NULL,
  state VARCHAR(24) NOT NULL DEFAULT 'UPLOADING',
  reserved_bytes BIGINT NOT NULL,
  stored_bytes BIGINT NOT NULL DEFAULT 0,
  assembly_bytes BIGINT NOT NULL DEFAULT 0,
  expires_at DATETIME(3) NOT NULL,
  lease_token CHAR(36) NULL,
  lease_until DATETIME(3) NULL,
  asset_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  error_code VARCHAR(64) NULL,
  error_message VARCHAR(255) NULL,
  cleanup_state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  cleanup_token CHAR(36) NULL,
  cleanup_until DATETIME(3) NULL,
  cleanup_error VARCHAR(64) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_upload_request(owner_id,request_key),
  KEY idx_upload_work(state,lease_until),
  KEY idx_upload_cleanup(cleanup_state,expires_at),
  CONSTRAINT fk_upload_asset FOREIGN KEY(asset_id) REFERENCES gcw_media_assets(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_media_parts (
  session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  part_index INT NOT NULL,
  size_bytes BIGINT NOT NULL,
  sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY(session_id,part_index),
  CONSTRAINT fk_part_session FOREIGN KEY(session_id) REFERENCES gcw_media_uploads(id)
) ENGINE=InnoDB;

CREATE TABLE gcw_media_writes (
  session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  part_index INT NOT NULL,
  token CHAR(36) NOT NULL,
  lease_until DATETIME(3) NOT NULL,
  PRIMARY KEY(session_id,part_index),
  CONSTRAINT fk_write_session FOREIGN KEY(session_id) REFERENCES gcw_media_uploads(id)
) ENGINE=InnoDB;

CREATE TABLE gcw_media_grants (
  token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  asset_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  course_id BIGINT NULL,
  actor_id VARCHAR(160) NOT NULL,
  actor_type VARCHAR(16) NOT NULL,
  purpose VARCHAR(16) NOT NULL,
  expires_at DATETIME(3) NOT NULL,
  KEY idx_grant_expiry(expires_at),
  CONSTRAINT fk_grant_asset FOREIGN KEY(asset_id) REFERENCES gcw_media_assets(id),
  CONSTRAINT fk_grant_course FOREIGN KEY(course_id) REFERENCES gcw_courses(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
