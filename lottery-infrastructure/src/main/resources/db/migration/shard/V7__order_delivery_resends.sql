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

-- Orders written before grant types were honoured: a manual grant that is not delivered yet waits for an
-- operator, like new ones (grant_type 3 = MANUAL, grant_state 2 = HELD). Without this, a message for such an
-- order would deliver it without approval. This runs in the version that starts holding manual grants, so
-- every waiting manual grant found here predates approvals; later ones are created held, and an operator's
-- release is never undone by a migration.
UPDATE user_strategy_export_000 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
UPDATE user_strategy_export_001 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
UPDATE user_strategy_export_002 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
UPDATE user_strategy_export_003 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
