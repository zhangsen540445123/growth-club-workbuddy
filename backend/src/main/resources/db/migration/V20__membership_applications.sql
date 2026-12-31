ALTER TABLE gcw_profiles
  ADD COLUMN membership_method VARCHAR(24) NOT NULL DEFAULT 'PHONE_ROSTER',
  ADD COLUMN membership_application_id BIGINT NULL;

CREATE TABLE gcw_membership_applications (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  openid VARCHAR(128) NOT NULL,
  display_name VARCHAR(30) NOT NULL,
  reason VARCHAR(1000) NOT NULL,
  contact_hint VARCHAR(200) NULL,
  request_key VARCHAR(100) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  version BIGINT NOT NULL DEFAULT 0,
  reviewer_id VARCHAR(128) NULL,
  reviewer_name VARCHAR(64) NULL,
  rejection_reason VARCHAR(500) NULL,
  member_user_id VARCHAR(128) NULL,
  invite_id BIGINT NULL,
  closed_reason VARCHAR(64) NULL,
  reviewed_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  pending_openid VARCHAR(128) GENERATED ALWAYS AS (CASE WHEN status='PENDING' THEN openid ELSE NULL END) STORED,
  UNIQUE KEY uk_application_pending (pending_openid),
  UNIQUE KEY uk_application_request (openid,request_key),
  KEY idx_application_status (status,created_at,id),
  KEY idx_application_identity (openid,id),
  CONSTRAINT chk_application_status CHECK (status IN ('PENDING','APPROVED','REJECTED','WITHDRAWN','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
