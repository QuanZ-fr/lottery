-- Same column name as the rest of the code base: u_id -> user_id.
ALTER TABLE user_take_activity RENAME COLUMN u_id TO user_id;
ALTER TABLE user_take_activity_count RENAME COLUMN u_id TO user_id;
ALTER TABLE user_take_activity_count RENAME INDEX idx_uId_activityId TO uk_user_activity;
ALTER TABLE user_strategy_export_000 RENAME COLUMN u_id TO user_id;
ALTER TABLE user_strategy_export_001 RENAME COLUMN u_id TO user_id;
ALTER TABLE user_strategy_export_002 RENAME COLUMN u_id TO user_id;
ALTER TABLE user_strategy_export_003 RENAME COLUMN u_id TO user_id;

-- Lookup of a user's unfinished participation.
CREATE INDEX idx_user_activity_state ON user_take_activity (user_id, activity_id, state);
