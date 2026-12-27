CREATE TABLE gcw_qa_rounds (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  year INT NOT NULL,
  issue INT NOT NULL,
  title VARCHAR(255) NOT NULL,
  description TEXT NULL,
  opens_at DATETIME(3) NOT NULL,
  closes_at DATETIME(3) NOT NULL,
  live_starts_at DATETIME(3) NULL,
  live_ends_at DATETIME(3) NULL,
  meeting_url VARCHAR(1024) NOT NULL DEFAULT '',
  meeting_number VARCHAR(128) NOT NULL DEFAULT '',
  capacity INT NOT NULL DEFAULT 10,
  enabled TINYINT NOT NULL DEFAULT 0,
  closed TINYINT NOT NULL DEFAULT 0,
  cancelled TINYINT NOT NULL DEFAULT 0,
  archived TINYINT NOT NULL DEFAULT 0,
  cancel_reason VARCHAR(1000) NOT NULL DEFAULT '',
  version INT NOT NULL DEFAULT 1,
  created_by VARCHAR(160) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_qa_issue(year,issue),
  KEY idx_qa_round_time(enabled,opens_at,closes_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE gcw_qa_control (
  id INT PRIMARY KEY, current_round_id BIGINT NULL,
  CONSTRAINT fk_qa_current FOREIGN KEY(current_round_id) REFERENCES gcw_qa_rounds(id)
) ENGINE=InnoDB;
INSERT INTO gcw_qa_control(id) VALUES(1);
ALTER TABLE gcw_questions
  ADD COLUMN round_id BIGINT NULL,
  ADD COLUMN situation TEXT NULL,
  ADD COLUMN problem TEXT NULL,
  ADD COLUMN action_text TEXT NULL,
  ADD COLUMN help_text TEXT NULL,
  ADD COLUMN withdrawn TINYINT NOT NULL DEFAULT 0,
  ADD COLUMN version INT NOT NULL DEFAULT 1,
  ADD COLUMN sort_order INT NOT NULL DEFAULT 0,
  ADD COLUMN updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  ADD UNIQUE KEY uk_qa_member(round_id,user_id),
  ADD CONSTRAINT fk_question_round FOREIGN KEY(round_id) REFERENCES gcw_qa_rounds(id);
CREATE TABLE gcw_qa_materials (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  round_id BIGINT NULL,
  question_id BIGINT NULL,
  kind VARCHAR(24) NOT NULL,
  payload JSON NOT NULL,
  state VARCHAR(24) NOT NULL DEFAULT 'draft',
  revision INT NOT NULL DEFAULT 1,
  created_by VARCHAR(160) NOT NULL,
  reviewed_by VARCHAR(160) NULL,
  reviewed_at DATETIME(3) NULL,
  published_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_qa_material(round_id,kind,state),
  KEY idx_qa_answer(question_id,state),
  CONSTRAINT chk_qa_material_kind CHECK(kind IN ('internal','transcript','replay','answer')),
  CONSTRAINT chk_qa_material_state CHECK(state IN ('draft','reviewed','published','superseded','withdrawn')),
  CONSTRAINT fk_qa_material_round FOREIGN KEY(round_id) REFERENCES gcw_qa_rounds(id),
  CONSTRAINT fk_qa_material_question FOREIGN KEY(question_id) REFERENCES gcw_questions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE gcw_qa_feedback (
  question_id BIGINT NOT NULL, user_id VARCHAR(128) NOT NULL,
  inspired TINYINT NOT NULL DEFAULT 0, try_it TINYINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY(question_id,user_id),
  CONSTRAINT fk_qa_feedback_question FOREIGN KEY(question_id) REFERENCES gcw_questions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE gcw_qa_feed (
  question_id BIGINT PRIMARY KEY, post_id BIGINT NOT NULL UNIQUE,
  CONSTRAINT fk_qa_feed_question FOREIGN KEY(question_id) REFERENCES gcw_questions(id),
  CONSTRAINT fk_qa_feed_post FOREIGN KEY(post_id) REFERENCES gcw_posts(id)
) ENGINE=InnoDB;
CREATE TABLE gcw_qa_events (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_key VARCHAR(190) NOT NULL UNIQUE,
  round_id BIGINT NULL, target_user_id VARCHAR(128) NULL,
  title VARCHAR(255) NOT NULL, target_type VARCHAR(64) NOT NULL, target_id VARCHAR(128) NOT NULL,
  delivered TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_qa_event_round FOREIGN KEY(round_id) REFERENCES gcw_qa_rounds(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
ALTER TABLE gcw_media_grants
  ADD COLUMN business_type VARCHAR(16) NOT NULL DEFAULT 'course',
  ADD COLUMN qa_round_id BIGINT NULL,
  ADD COLUMN qa_material_id BIGINT NULL,
  ADD CONSTRAINT fk_grant_qa_round FOREIGN KEY(qa_round_id) REFERENCES gcw_qa_rounds(id),
  ADD CONSTRAINT fk_grant_qa_material FOREIGN KEY(qa_material_id) REFERENCES gcw_qa_materials(id);
