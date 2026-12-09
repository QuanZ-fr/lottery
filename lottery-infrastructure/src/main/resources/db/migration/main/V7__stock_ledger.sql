-- The database caps each activity's stock, whatever Redis says: a Redis counter restored from an old state
-- (failover to a lagging replica, backup) could grant units again, but each unit also needs a claim here.
ALTER TABLE activity ADD COLUMN stock_claimed INT NOT NULL DEFAULT 0;

-- Takes of earlier versions have no claim: count them from the stock the stock job last showed. Run the stock
-- job with draws paused before upgrading, so that it is up to date.
UPDATE activity SET stock_claimed = GREATEST(0, COALESCE(stock_count, 0) - COALESCE(stock_surplus_count, stock_count, 0));

CREATE TABLE activity_stock_claim (
    activity_id BIGINT NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    take_id BIGINT NOT NULL,
    confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (activity_id, user_id, take_id),
    KEY idx_unconfirmed (activity_id, confirmed, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
