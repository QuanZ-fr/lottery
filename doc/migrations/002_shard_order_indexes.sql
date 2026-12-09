-- Apply once on each user shard (lottery_01 and lottery_02 in the supplied schema).
-- Verify existing (u_id, order_id) pairs are unique before applying.
ALTER TABLE user_strategy_export_000
    ADD UNIQUE KEY uk_user_order (u_id, order_id),
    ADD KEY idx_invoice_retry (mq_state, update_time, id);
ALTER TABLE user_strategy_export_001
    ADD UNIQUE KEY uk_user_order (u_id, order_id),
    ADD KEY idx_invoice_retry (mq_state, update_time, id);
ALTER TABLE user_strategy_export_002
    ADD UNIQUE KEY uk_user_order (u_id, order_id),
    ADD KEY idx_invoice_retry (mq_state, update_time, id);
ALTER TABLE user_strategy_export_003
    ADD UNIQUE KEY uk_user_order (u_id, order_id),
    ADD KEY idx_invoice_retry (mq_state, update_time, id);
