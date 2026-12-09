-- A take now writes its guard row before Redis counts its stock unit, so that a Redis counter rebuilt after a
-- data loss also counts the takes still in progress. Rows written by earlier versions have no activity.
ALTER TABLE participation_stock_guard ADD COLUMN activity_id BIGINT NULL;
CREATE INDEX idx_activity_held ON participation_stock_guard (activity_id, released);
