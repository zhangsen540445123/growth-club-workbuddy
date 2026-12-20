CREATE TABLE gcw_file_blobs (
  id BIGINT NOT NULL AUTO_INCREMENT,
  sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  size_bytes BIGINT NOT NULL,
  storage_path VARCHAR(1024) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_blob_content (sha256, size_bytes)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE gcw_files
  ADD COLUMN blob_id BIGINT NULL,
  ADD KEY idx_file_blob (blob_id),
  ADD CONSTRAINT fk_file_blob FOREIGN KEY (blob_id) REFERENCES gcw_file_blobs(id);
