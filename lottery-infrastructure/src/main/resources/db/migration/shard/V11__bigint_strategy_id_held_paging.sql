-- Ids are 64-bit everywhere else: a strategy id above 2^31 failed on the first participation.
ALTER TABLE user_take_activity MODIFY strategy_id BIGINT DEFAULT NULL;

-- Held orders are paged by order id.
ALTER TABLE user_strategy_export_000 ADD KEY idx_held_order (grant_state, order_id);
ALTER TABLE user_strategy_export_001 ADD KEY idx_held_order (grant_state, order_id);
ALTER TABLE user_strategy_export_002 ADD KEY idx_held_order (grant_state, order_id);
ALTER TABLE user_strategy_export_003 ADD KEY idx_held_order (grant_state, order_id);
