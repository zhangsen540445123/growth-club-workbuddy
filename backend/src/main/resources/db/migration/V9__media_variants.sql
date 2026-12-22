CREATE TABLE gcw_media_variants (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  asset_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  blob_id BIGINT NULL,
  variant_type VARCHAR(16) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'RESERVED',
  label VARCHAR(120) NULL,
  language_tag VARCHAR(35) NULL,
  content_type VARCHAR(120) NULL,
  metadata_json JSON NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_media_variant_asset(asset_id),
  CONSTRAINT chk_media_variant_type CHECK(variant_type IN ('VIDEO','SUBTITLE')),
  CONSTRAINT fk_variant_asset FOREIGN KEY(asset_id) REFERENCES gcw_media_assets(id),
  CONSTRAINT fk_variant_blob FOREIGN KEY(blob_id) REFERENCES gcw_file_blobs(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
