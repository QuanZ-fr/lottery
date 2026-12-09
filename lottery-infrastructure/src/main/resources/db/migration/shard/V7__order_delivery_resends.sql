-- Orders that automatic delivery gave up on are held for an operator (grant_state 2) after a number of resends.
ALTER TABLE user_strategy_export_000
    ADD COLUMN delivery_resends INT NOT NULL DEFAULT 0,
    ADD KEY idx_grant_state (grant_state, update_time, id);
ALTER TABLE user_strategy_export_001
    ADD COLUMN delivery_resends INT NOT NULL DEFAULT 0,
    ADD KEY idx_grant_state (grant_state, update_time, id);
ALTER TABLE user_strategy_export_002
    ADD COLUMN delivery_resends INT NOT NULL DEFAULT 0,
    ADD KEY idx_grant_state (grant_state, update_time, id);
ALTER TABLE user_strategy_export_003
    ADD COLUMN delivery_resends INT NOT NULL DEFAULT 0,
    ADD KEY idx_grant_state (grant_state, update_time, id);
