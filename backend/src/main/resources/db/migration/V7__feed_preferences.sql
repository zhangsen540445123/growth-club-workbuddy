CREATE TABLE gcw_user_prefs (
  user_id VARCHAR(128) NOT NULL PRIMARY KEY,
  hide_feed_badge TINYINT(1) NOT NULL DEFAULT 0,
  last_seen_feed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_post_unread ON gcw_posts(visibility,hidden,created_at,user_id);
CREATE INDEX idx_course_continue ON gcw_course_views(user_id,completed,last_viewed_at);
CREATE INDEX idx_post_course_owner_kind ON gcw_posts(course_id,user_id,kind);
