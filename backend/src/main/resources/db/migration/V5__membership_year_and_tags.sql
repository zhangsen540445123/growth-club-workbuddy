ALTER TABLE gcw_profiles
  ADD COLUMN member_year INT NULL,
  ADD COLUMN custom_tag VARCHAR(24) NULL;
ALTER TABLE gcw_member_invites
  ADD COLUMN member_year INT NULL,
  ADD COLUMN custom_tag VARCHAR(24) NULL;

UPDATE gcw_profiles
SET member_year=COALESCE(joined_year,YEAR(valid_from),YEAR(created_at),YEAR(CURRENT_DATE()));
UPDATE gcw_member_invites
SET member_year=COALESCE(YEAR(valid_from),YEAR(created_at),YEAR(CURRENT_DATE()));

CREATE INDEX idx_profile_member_year ON gcw_profiles(member_year,status);
CREATE INDEX idx_invite_member_year ON gcw_member_invites(member_year,status);

-- Serialize identity changes across instances, including cross-table phone checks.
CREATE TABLE gcw_identity_guard (
  id TINYINT NOT NULL PRIMARY KEY
) ENGINE=InnoDB;
INSERT INTO gcw_identity_guard(id) VALUES(1);
