-- Schema of the main database: activities, strategies, prizes, rule trees.

CREATE TABLE activity (
  id bigint NOT NULL AUTO_INCREMENT,
  activity_id bigint NOT NULL,
  activity_name varchar(64) DEFAULT NULL,
  activity_desc varchar(128) DEFAULT NULL,
  begin_date_time datetime(3) DEFAULT NULL,
  end_date_time datetime(3) DEFAULT NULL,
  stock_count int DEFAULT NULL,
  stock_surplus_count int DEFAULT NULL,
  take_count int DEFAULT NULL,
  strategy_id bigint DEFAULT NULL,
  state tinyint DEFAULT NULL,
  creator varchar(64) DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY unique_activity_id (activity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE award (
  id bigint NOT NULL AUTO_INCREMENT,
  award_id varchar(64) DEFAULT NULL,
  award_type tinyint DEFAULT NULL,
  award_name varchar(64) DEFAULT NULL,
  award_content varchar(128) DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY idx_award_id (award_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE rule_tree (
  id bigint NOT NULL AUTO_INCREMENT,
  tree_name varchar(64) DEFAULT NULL,
  tree_desc varchar(128) DEFAULT NULL,
  tree_root_node_id bigint DEFAULT NULL,
  create_time datetime(3) DEFAULT NULL,
  update_time datetime(3) DEFAULT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE rule_tree_node (
  id bigint NOT NULL AUTO_INCREMENT,
  tree_id int DEFAULT NULL,
  node_type int DEFAULT NULL,
  node_value varchar(32) DEFAULT NULL,
  rule_key varchar(16) DEFAULT NULL,
  rule_desc varchar(32) DEFAULT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE rule_tree_node_line (
  id bigint NOT NULL AUTO_INCREMENT,
  tree_id bigint DEFAULT NULL,
  node_id_from bigint DEFAULT NULL,
  node_id_to bigint DEFAULT NULL,
  rule_limit_type int DEFAULT NULL,
  rule_limit_value varchar(32) DEFAULT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE strategy (
  id bigint NOT NULL AUTO_INCREMENT,
  strategy_id bigint NOT NULL,
  strategy_desc varchar(128) DEFAULT NULL,
  strategy_mode tinyint DEFAULT NULL,
  grant_type tinyint DEFAULT NULL,
  grant_date datetime(3) DEFAULT NULL,
  ext_info varchar(128) DEFAULT NULL,
  create_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  update_time datetime(3) DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY strategy_strategyId_uindex (strategy_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE strategy_detail (
  id bigint NOT NULL AUTO_INCREMENT,
  strategy_id bigint NOT NULL,
  award_id varchar(64) DEFAULT NULL,
  award_name varchar(128) DEFAULT NULL,
  award_count int DEFAULT NULL,
  award_surplus_count int DEFAULT '0',
  award_rate decimal(5,2) DEFAULT NULL,
  create_time datetime DEFAULT CURRENT_TIMESTAMP,
  update_time datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_strategy_award (strategy_id,award_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
