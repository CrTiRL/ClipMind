CREATE DATABASE IF NOT EXISTS clipmind CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE clipmind;

CREATE TABLE IF NOT EXISTS user_info (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(64) NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  account_type VARCHAR(24) NOT NULL DEFAULT 'STANDARD',
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  is_deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_user_username(username)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS media_task_record (
  id VARCHAR(64) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  file_md5 CHAR(32) NOT NULL,
  file_name VARCHAR(255) NOT NULL,
  file_url VARCHAR(1024) NULL,
  status TINYINT NOT NULL DEFAULT 0 COMMENT '0 waiting upload,1 queued,2 processing,3 completed,4 failed,5 merge failed',
  error_msg VARCHAR(2000) NULL,
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  is_deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_task_file_md5(file_md5),
  KEY idx_task_user_time(user_id,create_time),
  KEY idx_task_status_time(status,create_time),
  CONSTRAINT chk_task_status CHECK(status BETWEEN 0 AND 5)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS media_transcription (
  id VARCHAR(64) PRIMARY KEY,
  task_id VARCHAR(64) NOT NULL,
  transcription_content LONGTEXT NOT NULL,
  segments_json JSON NOT NULL,
  word_count INT NOT NULL DEFAULT 0,
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  is_deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_transcription_task(task_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ai_summary_result (
  id VARCHAR(64) PRIMARY KEY,
  task_id VARCHAR(64) NOT NULL,
  structured_data JSON NOT NULL,
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  is_deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_summary_task(task_id)
) ENGINE=InnoDB;
