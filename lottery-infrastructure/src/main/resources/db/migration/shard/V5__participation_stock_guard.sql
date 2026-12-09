CREATE TABLE participation_stock_guard (
    user_id VARCHAR(64) NOT NULL,
    take_id BIGINT NOT NULL,
    released BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (user_id, take_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
