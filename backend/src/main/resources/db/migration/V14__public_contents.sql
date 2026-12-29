CREATE TABLE gcw_public_contents (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  type VARCHAR(16) NOT NULL,
  draft JSON NOT NULL,
  published JSON NULL,
  published_title VARCHAR(200) NULL,
  published_summary TEXT NULL,
  published_sort INT NOT NULL DEFAULT 0,
  revision INT NOT NULL DEFAULT 1,
  published_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_public_listing(type, published_sort, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE gcw_public_images (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  file_id BIGINT NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_public_image_file(file_id),
  CONSTRAINT fk_public_image_file FOREIGN KEY(file_id) REFERENCES gcw_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE gcw_public_content_images (
  content_id BIGINT NOT NULL,
  image_id BIGINT NOT NULL,
  version_kind VARCHAR(16) NOT NULL,
  PRIMARY KEY(content_id,image_id,version_kind),
  CONSTRAINT fk_public_ref_content FOREIGN KEY(content_id) REFERENCES gcw_public_contents(id),
  CONSTRAINT fk_public_ref_image FOREIGN KEY(image_id) REFERENCES gcw_public_images(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO gcw_role_permissions(role,perm_key,enabled) VALUES
('admin','manage_public_content',1),('operator','manage_public_content',1),
('assistant','manage_public_content',0),('member','manage_public_content',0);
