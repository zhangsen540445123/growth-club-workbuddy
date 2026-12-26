CREATE TABLE gcw_badge_themes (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'draft',
  revision BIGINT NOT NULL DEFAULT 1,
  preview_revision BIGINT NULL,
  preview_catalog_hash CHAR(64) NULL,
  created_by VARCHAR(64) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_badge_theme_images (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  theme_id VARCHAR(36) NOT NULL,
  file_id BIGINT NOT NULL,
  filename VARCHAR(512) NOT NULL,
  width INT NOT NULL,
  height INT NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_badge_image_theme FOREIGN KEY (theme_id) REFERENCES gcw_badge_themes(id),
  CONSTRAINT fk_badge_image_file FOREIGN KEY (file_id) REFERENCES gcw_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_badge_theme_slots (
  theme_id VARCHAR(36) NOT NULL,
  badge_key VARCHAR(64) NOT NULL,
  image_id VARCHAR(36) NULL,
  builtin_path VARCHAR(255) NULL,
  PRIMARY KEY (theme_id,badge_key),
  CONSTRAINT fk_badge_slot_theme FOREIGN KEY (theme_id) REFERENCES gcw_badge_themes(id),
  CONSTRAINT fk_badge_slot_badge FOREIGN KEY (badge_key) REFERENCES gcw_badges(`key`),
  CONSTRAINT fk_badge_slot_image FOREIGN KEY (image_id) REFERENCES gcw_badge_theme_images(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_badge_theme_imports (
  theme_id VARCHAR(36) NOT NULL,
  request_id VARCHAR(64) NOT NULL,
  payload_hash CHAR(64) NOT NULL,
  result_json JSON NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (theme_id,request_id),
  CONSTRAINT fk_badge_import_theme FOREIGN KEY (theme_id) REFERENCES gcw_badge_themes(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO gcw_badge_themes(id,name,status,created_by) VALUES('builtin','原版徽章','published','system');
INSERT INTO gcw_badge_theme_slots(theme_id,badge_key,builtin_path)
SELECT 'builtin',`key`,CONCAT('/assets/ui/badge-',icon,IF(hidden=1,'-hidden',''),'.png')
FROM gcw_badges WHERE `key` IN ('first','dream','direction','learn','review','good','restart','warm','surprise');
INSERT INTO gcw_app_config(`key`,value,updated_by) VALUES('_badgeTheme',JSON_OBJECT('themeId','builtin','version',1),'system');
