ALTER TABLE gcw_media_uploads
  ADD COLUMN purpose VARCHAR(24) NOT NULL DEFAULT 'MEDIA_ASSET';

ALTER TABLE gcw_vod_assets
  ADD COLUMN source_type VARCHAR(24) NOT NULL DEFAULT 'TENCENT_MEETING',
  MODIFY COLUMN meeting_record_id VARCHAR(128) NULL,
  MODIFY COLUMN record_file_id VARCHAR(128) NULL,
  ADD CONSTRAINT chk_vod_source CHECK (
    (source_type='TENCENT_MEETING' AND meeting_record_id IS NOT NULL AND record_file_id IS NOT NULL) OR
    (source_type='LOCAL_UPLOAD' AND meeting_record_id IS NULL AND record_file_id IS NULL)
  );

ALTER TABLE gcw_video_imports
  ADD COLUMN local_upload_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  ADD UNIQUE KEY uk_import_local_upload(local_upload_id),
  ADD CONSTRAINT fk_import_local_upload FOREIGN KEY(local_upload_id) REFERENCES gcw_media_uploads(id);
