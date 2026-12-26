CREATE TABLE gcw_appearance_themes (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'draft',
  revision BIGINT NOT NULL DEFAULT 1,
  definition JSON NOT NULL,
  preview_revision BIGINT NULL,
  preview_hash CHAR(64) NULL,
  created_by VARCHAR(64) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_appearance_images (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  theme_id VARCHAR(36) NOT NULL,
  file_id BIGINT NOT NULL,
  filename VARCHAR(255) NOT NULL,
  content_type VARCHAR(32) NOT NULL,
  width INT NOT NULL,
  height INT NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_appearance_image_theme FOREIGN KEY (theme_id) REFERENCES gcw_appearance_themes(id),
  CONSTRAINT fk_appearance_image_file FOREIGN KEY (file_id) REFERENCES gcw_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO gcw_appearance_themes(id,name,status,definition,created_by) VALUES
('forest-original-v1','森林绿原版','published',JSON_OBJECT('schemaVersion',1,'name','森林绿原版','basePreset','forest-original-v1'),'system'),
('orange-light-v1.3','橙光浅色 V1.3','published',JSON_OBJECT('schemaVersion',1,'name','橙光浅色 V1.3','basePreset','orange-light-v1.3'),'system');
INSERT INTO gcw_app_config(`key`,value,updated_by) VALUES('_appearance',JSON_OBJECT('themeId','forest-original-v1','version',1,'previousThemeId',NULL),'system');
INSERT INTO gcw_role_permissions(role,perm_key,enabled)
VALUES('admin','manage_appearance',1),('operator','manage_appearance',0),('assistant','manage_appearance',0);
