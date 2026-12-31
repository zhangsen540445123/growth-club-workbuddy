ALTER TABLE gcw_courses
  ADD COLUMN deleted_at DATETIME(3) NULL,
  ADD COLUMN deleted_by VARCHAR(160) NULL,
  ADD KEY idx_course_active(deleted_at,published);
ALTER TABLE gcw_video_imports ADD COLUMN hidden_at DATETIME(3) NULL;
ALTER TABLE gcw_files ADD COLUMN deleted_at DATETIME(3) NULL;

CREATE TABLE gcw_media_deletions (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  resource_type VARCHAR(16) NOT NULL,
  resource_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  environment VARCHAR(8) NOT NULL,
  state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  attempts INT NOT NULL DEFAULT 0,
  absence_checks INT NOT NULL DEFAULT 0,
  cloud_deleted TINYINT NOT NULL DEFAULT 0,
  next_attempt_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  error_message VARCHAR(255) NULL,
  requested_by VARCHAR(160) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_media_delete(resource_type,resource_id),
  KEY idx_media_delete_work(state,next_attempt_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

UPDATE gcw_courses SET source_type='NONE',video_url='',media_asset_id=NULL,vod_asset_id=NULL,vod_download_allowed=0
WHERE (source_type='EXTERNAL' AND TRIM(COALESCE(video_url,''))='') OR (source_type='UPLOAD' AND media_asset_id IS NULL);
