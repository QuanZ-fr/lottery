-- Orders written before grant types were honoured: a manual grant that is not delivered yet waits for an
-- operator, like new ones (grant_type 3 = MANUAL, grant_state 2 = HELD). Without this, a message for such an
-- order would deliver it without approval.
UPDATE user_strategy_export_000 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
UPDATE user_strategy_export_001 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
UPDATE user_strategy_export_002 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
UPDATE user_strategy_export_003 SET grant_state = 2, update_time = CURRENT_TIMESTAMP(3)
WHERE grant_type = 3 AND (grant_state IS NULL OR grant_state = 0);
