CREATE TABLE gcw_verified_phone_identities (
  phone VARCHAR(11) NOT NULL PRIMARY KEY,
  openid VARCHAR(128) NOT NULL,
  verified_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_verified_openid(openid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
