-- Idempotency key of the draw request that took the participation (NULL when the client sent none).
ALTER TABLE user_take_activity ADD COLUMN request_key varchar(64) DEFAULT NULL;
CREATE UNIQUE INDEX uk_user_request ON user_take_activity (user_id, request_key);

-- Lookup of one participation, and the count of an activity's participations used by stock reconciliation.
CREATE INDEX idx_user_take ON user_take_activity (user_id, take_id);
CREATE INDEX idx_activity ON user_take_activity (activity_id);
