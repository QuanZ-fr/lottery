-- Stale holds are found from the database too, not only from Redis: a request that stopped between writing its
-- hold and calling Redis left a hold that no pending unit points to.
ALTER TABLE participation_stock_guard ADD COLUMN create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);
CREATE INDEX idx_activity_stale ON participation_stock_guard (activity_id, released, create_time);
