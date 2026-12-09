-- Schema of each user database. user_strategy_export is split into 4 tables (lottery.datasource.table-count).

CREATE TABLE user_strategy_export_000 (
  id bigint NOT NULL AUTO_INCREMENT,
  u_id varchar(64) DEFAULT NULL,
  activity_id bigint DEFAULT NULL,
  order_id bigint DEFAULT NULL,
  strategy_id bigint DEFAULT NULL,
  strategy_mode tinyint DEFAULT NULL,
  grant_type tinyint DEFAULT NULL,
  grant_date datetime(3) DEFAULT NULL,
  grant_state tinyint DEFAULT NULL,
  award_id varchar(64) DEFAULT NULL,
  award_type tinyint DEFAULT NULL,
  award_name varchar(64) DEFAULT NULL,
  award_content varchar(128) DEFAULT NULL,
  uuid varchar(128) DEFAULT NULL,
  mq_state tinyint DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE user_strategy_export_001 (
  id bigint NOT NULL AUTO_INCREMENT,
  u_id varchar(64) DEFAULT NULL,
  activity_id bigint DEFAULT NULL,
  order_id bigint DEFAULT NULL,
  strategy_id bigint DEFAULT NULL,
  strategy_mode tinyint DEFAULT NULL,
  grant_type tinyint DEFAULT NULL,
  grant_date datetime(3) DEFAULT NULL,
  grant_state tinyint DEFAULT NULL,
  award_id varchar(64) DEFAULT NULL,
  award_type tinyint DEFAULT NULL,
  award_name varchar(64) DEFAULT NULL,
  award_content varchar(128) DEFAULT NULL,
  uuid varchar(128) DEFAULT NULL,
  mq_state tinyint DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE user_strategy_export_002 (
  id bigint NOT NULL AUTO_INCREMENT,
  u_id varchar(64) DEFAULT NULL,
  activity_id bigint DEFAULT NULL,
  order_id bigint DEFAULT NULL,
  strategy_id bigint DEFAULT NULL,
  strategy_mode tinyint DEFAULT NULL,
  grant_type tinyint DEFAULT NULL,
  grant_date datetime(3) DEFAULT NULL,
  grant_state tinyint DEFAULT NULL,
  award_id varchar(64) DEFAULT NULL,
  award_type tinyint DEFAULT NULL,
  award_name varchar(64) DEFAULT NULL,
  award_content varchar(128) DEFAULT NULL,
  uuid varchar(128) DEFAULT NULL,
  mq_state tinyint DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE user_strategy_export_003 (
  id bigint NOT NULL AUTO_INCREMENT,
  u_id varchar(64) DEFAULT NULL,
  activity_id bigint DEFAULT NULL,
  order_id bigint DEFAULT NULL,
  strategy_id bigint DEFAULT NULL,
  strategy_mode tinyint DEFAULT NULL,
  grant_type tinyint DEFAULT NULL,
  grant_date datetime(3) DEFAULT NULL,
  grant_state tinyint DEFAULT NULL,
  award_id varchar(64) DEFAULT NULL,
  award_type tinyint DEFAULT NULL,
  award_name varchar(64) DEFAULT NULL,
  award_content varchar(128) DEFAULT NULL,
  uuid varchar(128) DEFAULT NULL,
  mq_state tinyint DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE user_take_activity (
  id bigint NOT NULL AUTO_INCREMENT,
  u_id varchar(64) DEFAULT NULL,
  take_id bigint DEFAULT NULL,
  activity_id bigint DEFAULT NULL,
  activity_name varchar(64) DEFAULT NULL,
  take_date datetime(3) DEFAULT NULL,
  take_count int DEFAULT NULL,
  strategy_id int DEFAULT NULL,
  state tinyint DEFAULT NULL,
  uuid varchar(128) DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE user_take_activity_count (
  id bigint NOT NULL AUTO_INCREMENT,
  u_id varchar(64) DEFAULT NULL,
  activity_id bigint DEFAULT NULL,
  total_count int DEFAULT NULL,
  left_count int DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_uId_activityId (u_id,activity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
