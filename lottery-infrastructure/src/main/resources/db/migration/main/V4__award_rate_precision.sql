-- Award rates with six decimals (0.000001 = one in a million) instead of two (at least 1%).
ALTER TABLE strategy_detail MODIFY award_rate DECIMAL(7, 6) NOT NULL;

-- Scan of approved and running activities by the scheduler.
CREATE INDEX idx_activity_state ON activity (state, activity_id);
