ALTER TABLE gcw_courses
  ADD COLUMN public_access TINYINT(1) NOT NULL DEFAULT 0,
  ADD COLUMN assignment_html MEDIUMTEXT NULL;

CREATE TABLE gcw_course_attachments (
  course_id BIGINT NOT NULL,
  file_id BIGINT NOT NULL,
  display_name VARCHAR(255) NOT NULL,
  sort_order INT NOT NULL DEFAULT 0,
  PRIMARY KEY(course_id,file_id),
  CONSTRAINT fk_attachment_course FOREIGN KEY(course_id) REFERENCES gcw_courses(id),
  CONSTRAINT fk_attachment_file FOREIGN KEY(file_id) REFERENCES gcw_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
