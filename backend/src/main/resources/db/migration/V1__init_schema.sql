
CREATE TABLE sys_admin_users (
  id BIGINT NOT NULL AUTO_INCREMENT,
  username VARCHAR(64) NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  display_name VARCHAR(64) NOT NULL,
  role VARCHAR(16) NOT NULL DEFAULT 'admin',
  status VARCHAR(16) NOT NULL DEFAULT 'active',
  linked_profile_user_id VARCHAR(128) NULL,
  last_login_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_username (username),
  KEY idx_admin_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_years (
  year INT NOT NULL,
  annual_theme VARCHAR(255) NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'active',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (year),
  CONSTRAINT chk_year_status CHECK (status IN ('active','archived'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_member_groups (
  group_no INT NOT NULL,
  name VARCHAR(64) NOT NULL,
  assistant_user_id VARCHAR(128) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (group_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_profiles (
  user_id VARCHAR(128) NOT NULL,
  member_no VARCHAR(64) NULL,
  display_name VARCHAR(64) NOT NULL DEFAULT '会员',
  avatar VARCHAR(512) NULL,
  avatar_url VARCHAR(1024) NULL,
  role VARCHAR(16) NOT NULL DEFAULT 'member',
  status VARCHAR(16) NOT NULL DEFAULT 'active',
  valid_from DATE NULL,
  valid_until DATE NULL,
  group_no INT NULL,
  joined_year INT NULL,
  rights VARCHAR(512) NULL,
  contact VARCHAR(32) NULL,
  archive JSON NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id),
  UNIQUE KEY uk_profile_member_no (member_no),
  UNIQUE KEY uk_profile_contact (contact),
  KEY idx_profile_role_status (role,status),
  KEY idx_profile_group (group_no),
  CONSTRAINT chk_profile_role CHECK (role IN ('admin','operator','assistant','member')),
  CONSTRAINT chk_profile_status CHECK (status IN ('active','paused','expired')),
  CONSTRAINT fk_profile_group FOREIGN KEY (group_no) REFERENCES gcw_member_groups(group_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_member_invites (
  id BIGINT NOT NULL AUTO_INCREMENT,
  code VARCHAR(64) NOT NULL,
  member_no VARCHAR(64) NULL,
  display_name VARCHAR(64) NOT NULL,
  role VARCHAR(16) NOT NULL DEFAULT 'member',
  group_no INT NULL,
  rights VARCHAR(512) NULL,
  valid_from DATE NULL,
  valid_until DATE NULL,
  contact VARCHAR(32) NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'pending',
  bound_user_id VARCHAR(128) NULL,
  bound_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  pending_phone_key VARCHAR(32) GENERATED ALWAYS AS (CASE WHEN status='pending' AND contact IS NOT NULL AND contact<>'' THEN LOWER(TRIM(contact)) ELSE NULL END) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_invite_code (code),
  UNIQUE KEY uk_invite_member_no (member_no),
  UNIQUE KEY uk_invite_pending_phone (pending_phone_key),
  KEY idx_invite_contact (contact),
  KEY idx_invite_status (status),
  CONSTRAINT chk_invite_role CHECK (role IN ('admin','operator','assistant','member')),
  CONSTRAINT chk_invite_status CHECK (status IN ('pending','bound','revoked'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_wechat_identities (
  id BIGINT NOT NULL AUTO_INCREMENT,
  openid VARCHAR(128) NOT NULL,
  unionid VARCHAR(128) NULL,
  user_id VARCHAR(128) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_wechat_openid (openid),
  KEY idx_wechat_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_month_themes (
  year INT NOT NULL,
  month INT NOT NULL,
  title VARCHAR(255) NOT NULL,
  eyebrow VARCHAR(255) NULL,
  description TEXT NULL,
  published TINYINT(1) NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (year,month),
  CONSTRAINT chk_month_range CHECK (month BETWEEN 1 AND 12)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_courses (
  id BIGINT NOT NULL AUTO_INCREMENT,
  year INT NOT NULL DEFAULT 2027,
  month INT NOT NULL,
  title VARCHAR(255) NOT NULL,
  description TEXT NULL,
  assignment TEXT NULL,
  video_url VARCHAR(1024) NULL,
  sort_order INT NOT NULL DEFAULT 0,
  published TINYINT(1) NOT NULL DEFAULT 0,
  published_at DATETIME(3) NULL,
  created_by VARCHAR(128) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_course_year_month (year,month,published),
  CONSTRAINT chk_course_month CHECK (month BETWEEN 1 AND 12)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_assignment_templates (
  id BIGINT NOT NULL AUTO_INCREMENT,
  course_id BIGINT NULL,
  title VARCHAR(255) NOT NULL,
  prompt TEXT NULL,
  active TINYINT(1) NOT NULL DEFAULT 1,
  sort_order INT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  CONSTRAINT fk_template_course FOREIGN KEY (course_id) REFERENCES gcw_courses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_learning_progress (
  user_id VARCHAR(128) NOT NULL,
  course_id BIGINT NOT NULL,
  completed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id,course_id),
  CONSTRAINT fk_progress_course FOREIGN KEY (course_id) REFERENCES gcw_courses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_course_views (
  course_id BIGINT NOT NULL,
  user_id VARCHAR(128) NOT NULL,
  view_count INT NOT NULL DEFAULT 1,
  first_viewed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  last_viewed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  last_position DECIMAL(14,2) NOT NULL DEFAULT 0,
  watched_seconds DECIMAL(14,2) NOT NULL DEFAULT 0,
  completed TINYINT(1) NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (course_id,user_id),
  KEY idx_course_view_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_course_view_events (
  id BIGINT NOT NULL AUTO_INCREMENT,
  course_id BIGINT NOT NULL,
  user_id VARCHAR(128) NOT NULL,
  duration_seconds DECIMAL(14,2) NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_course_event_day (created_at),
  KEY idx_course_event_course (course_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_tags (
  `key` VARCHAR(64) NOT NULL,
  label VARCHAR(128) NOT NULL,
  category VARCHAR(32) NOT NULL DEFAULT '广场分类',
  sort_order INT NOT NULL DEFAULT 0,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  official TINYINT(1) NOT NULL DEFAULT 0,
  note VARCHAR(512) NOT NULL DEFAULT '',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_posts (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(128) NOT NULL,
  owner_name VARCHAR(64) NULL,
  tag VARCHAR(128) NOT NULL DEFAULT '日常分享',
  title VARCHAR(255) NOT NULL DEFAULT '',
  body MEDIUMTEXT NOT NULL,
  image_path VARCHAR(1024) NULL,
  visibility VARCHAR(16) NOT NULL DEFAULT 'public',
  kind VARCHAR(32) NOT NULL DEFAULT 'post',
  course_id BIGINT NULL,
  pinned TINYINT(1) NOT NULL DEFAULT 0,
  featured TINYINT(1) NOT NULL DEFAULT 0,
  hidden TINYINT(1) NOT NULL DEFAULT 0,
  feedback TEXT NULL,
  feedback_by VARCHAR(128) NULL,
  feedback_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),

  KEY idx_post_feed (visibility,pinned,created_at),
  KEY idx_post_course (course_id,created_at),
  KEY idx_post_owner (user_id,created_at),
  CONSTRAINT chk_post_visibility CHECK (visibility IN ('public','private')),
  CONSTRAINT chk_post_kind CHECK (kind IN ('post','assignment','goodnews','review','official','restart')),
  CONSTRAINT fk_post_course FOREIGN KEY (course_id) REFERENCES gcw_courses(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_post_likes (
  post_id BIGINT NOT NULL,
  user_id VARCHAR(128) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (post_id,user_id),
  CONSTRAINT fk_like_post FOREIGN KEY (post_id) REFERENCES gcw_posts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_post_comments (
  id BIGINT NOT NULL AUTO_INCREMENT,
  post_id BIGINT NOT NULL,
  user_id VARCHAR(128) NOT NULL,
  author_name VARCHAR(64) NULL,
  body TEXT NOT NULL,
  to_name VARCHAR(64) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_comment_post (post_id,created_at),
  CONSTRAINT fk_comment_post FOREIGN KEY (post_id) REFERENCES gcw_posts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_post_bookmarks (
  post_id BIGINT NOT NULL,
  user_id VARCHAR(128) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (post_id,user_id),
  CONSTRAINT fk_bookmark_post FOREIGN KEY (post_id) REFERENCES gcw_posts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_review_questions (
  id BIGINT NOT NULL AUTO_INCREMENT,
  question_text VARCHAR(512) NOT NULL,
  sort_order INT NOT NULL DEFAULT 0,
  active TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_weekly_reviews (
  user_id VARCHAR(128) NOT NULL,
  week_start DATE NOT NULL,
  answers JSON NULL,
  draft JSON NULL,
  visibility VARCHAR(16) NOT NULL DEFAULT 'private',
  post_id BIGINT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id,week_start),
  KEY idx_review_week (week_start),
  CONSTRAINT chk_review_visibility CHECK (visibility IN ('private','public')),
  CONSTRAINT fk_review_post FOREIGN KEY (post_id) REFERENCES gcw_posts(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_questions (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(128) NOT NULL,
  author_name VARCHAR(64) NULL,
  body TEXT NOT NULL,
  visibility VARCHAR(16) NOT NULL DEFAULT 'public',
  status VARCHAR(16) NOT NULL DEFAULT '已提交',
  week_start DATE NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_question_feed (visibility,status,created_at),
  CONSTRAINT chk_question_visibility CHECK (visibility IN ('public','private')),
  CONSTRAINT chk_question_status CHECK (status IN ('已提交','待筛选','已入选','暂缓','已回答'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_answers (
  id BIGINT NOT NULL AUTO_INCREMENT,
  question_id BIGINT NOT NULL,
  user_id VARCHAR(128) NOT NULL,
  author_name VARCHAR(64) NULL,
  body TEXT NOT NULL,
  is_team TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_answer_question (question_id,created_at),
  CONSTRAINT fk_answer_question FOREIGN KEY (question_id) REFERENCES gcw_questions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_notifications (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(128) NOT NULL,
  title VARCHAR(255) NOT NULL,
  body TEXT NULL,
  kind VARCHAR(64) NOT NULL DEFAULT 'system',
  target_type VARCHAR(64) NULL,
  target_id VARCHAR(128) NULL,
  read_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  announcement_notify_key VARCHAR(256) GENERATED ALWAYS AS (CASE WHEN kind='announcement' AND target_type='announcement' THEN CONCAT(user_id, ':', COALESCE(target_id,'')) ELSE NULL END) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_notify_announcement (announcement_notify_key),
  KEY idx_notify_user (user_id,read_at,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_announcements (
  id BIGINT NOT NULL AUTO_INCREMENT,
  title VARCHAR(255) NOT NULL,
  body TEXT NULL,
  audience VARCHAR(16) NOT NULL DEFAULT 'all',
  audience_ref VARCHAR(128) NULL,
  published TINYINT(1) NOT NULL DEFAULT 0,
  published_at DATETIME(3) NULL,
  created_by VARCHAR(128) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_notice_published (published,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_growth_feedback (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(128) NOT NULL,
  title VARCHAR(255) NOT NULL DEFAULT '我的成长反馈',
  body TEXT NOT NULL,
  source VARCHAR(64) NOT NULL DEFAULT '人工编辑',
  status VARCHAR(16) NOT NULL DEFAULT 'draft',
  author_id VARCHAR(128) NULL,
  published_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_feedback_user (user_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_growth_rules (
  kind VARCHAR(64) NOT NULL,
  points INT NOT NULL DEFAULT 0,
  daily_cap INT NOT NULL DEFAULT 0,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  description VARCHAR(255) NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (kind)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_badges (
  `key` VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  description VARCHAR(512) NULL,
  icon VARCHAR(64) NOT NULL DEFAULT 'spark',
  hidden TINYINT(1) NOT NULL DEFAULT 0,
  condition_kind VARCHAR(64) NOT NULL DEFAULT 'manual',
  condition_value INT NOT NULL DEFAULT 1,
  sort_order INT NOT NULL DEFAULT 0,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  PRIMARY KEY (`key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_points_ledger (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(128) NOT NULL,
  kind VARCHAR(64) NOT NULL,
  ref_id VARCHAR(128) NOT NULL,
  points INT NOT NULL DEFAULT 0,
  day DATE NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_ledger_event (user_id,kind,ref_id),
  KEY idx_ledger_user (user_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_user_badges (
  user_id VARCHAR(128) NOT NULL,
  badge_key VARCHAR(64) NOT NULL,
  awarded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id,badge_key),
  CONSTRAINT fk_user_badge FOREIGN KEY (badge_key) REFERENCES gcw_badges(`key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_badge_boxes (
  user_id VARCHAR(128) NOT NULL,
  badge_key VARCHAR(64) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id,badge_key),
  CONSTRAINT fk_badge_box FOREIGN KEY (badge_key) REFERENCES gcw_badges(`key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_activity_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(128) NOT NULL,
  kind VARCHAR(64) NOT NULL,
  ref_id VARCHAR(128) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_activity_user (user_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_role_permissions (
  role VARCHAR(16) NOT NULL,
  perm_key VARCHAR(64) NOT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  PRIMARY KEY (role,perm_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_app_config (
  `key` VARCHAR(128) NOT NULL,
  value JSON NULL,
  updated_by VARCHAR(128) NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_files (
  id BIGINT NOT NULL AUTO_INCREMENT,
  owner_user_id VARCHAR(128) NOT NULL,
  kind VARCHAR(32) NOT NULL DEFAULT 'image',
  original_name VARCHAR(255) NULL,
  content_type VARCHAR(128) NULL,
  size_bytes BIGINT NOT NULL DEFAULT 0,
  storage_path VARCHAR(1024) NOT NULL,
  access_key VARCHAR(64) NOT NULL,
  visibility VARCHAR(16) NOT NULL DEFAULT 'private',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_file_access_key (access_key),
  KEY idx_file_owner (owner_user_id,created_at),
  CONSTRAINT chk_file_visibility CHECK (visibility IN ('public','private'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE gcw_audit_logs (
  id BIGINT NOT NULL AUTO_INCREMENT,
  actor_id VARCHAR(128) NULL,
  actor_name VARCHAR(64) NULL,
  action VARCHAR(128) NOT NULL,
  target_table VARCHAR(64) NULL,
  target_id VARCHAR(128) NULL,
  detail JSON NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_audit_created (created_at),
  KEY idx_audit_action (action)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
