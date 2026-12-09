-- Repairs V8. Version 7 already created manual-grant orders as held (2); an order of that kind found waiting
-- (0) by V8 had been released by an operator, and V8 held it again. Such orders were created after V7 was
-- applied and updated by V8 itself (update_time within V8's run, as recorded by Flyway). Orders from before
-- V7 stay held: they never went through an operator.
UPDATE user_strategy_export_000 o
JOIN flyway_schema_history v7 ON v7.version = '7' AND v7.success = 1
JOIN flyway_schema_history v8 ON v8.version = '8' AND v8.success = 1
SET o.grant_state = 0
WHERE o.grant_type = 3 AND o.grant_state = 2
  AND o.create_time >= v7.installed_on
  AND o.update_time BETWEEN TIMESTAMPADD(SECOND, -1, TIMESTAMPADD(MICROSECOND, -1000 * v8.execution_time, v8.installed_on))
                        AND TIMESTAMPADD(SECOND, 1, v8.installed_on);
UPDATE user_strategy_export_001 o
JOIN flyway_schema_history v7 ON v7.version = '7' AND v7.success = 1
JOIN flyway_schema_history v8 ON v8.version = '8' AND v8.success = 1
SET o.grant_state = 0
WHERE o.grant_type = 3 AND o.grant_state = 2
  AND o.create_time >= v7.installed_on
  AND o.update_time BETWEEN TIMESTAMPADD(SECOND, -1, TIMESTAMPADD(MICROSECOND, -1000 * v8.execution_time, v8.installed_on))
                        AND TIMESTAMPADD(SECOND, 1, v8.installed_on);
UPDATE user_strategy_export_002 o
JOIN flyway_schema_history v7 ON v7.version = '7' AND v7.success = 1
JOIN flyway_schema_history v8 ON v8.version = '8' AND v8.success = 1
SET o.grant_state = 0
WHERE o.grant_type = 3 AND o.grant_state = 2
  AND o.create_time >= v7.installed_on
  AND o.update_time BETWEEN TIMESTAMPADD(SECOND, -1, TIMESTAMPADD(MICROSECOND, -1000 * v8.execution_time, v8.installed_on))
                        AND TIMESTAMPADD(SECOND, 1, v8.installed_on);
UPDATE user_strategy_export_003 o
JOIN flyway_schema_history v7 ON v7.version = '7' AND v7.success = 1
JOIN flyway_schema_history v8 ON v8.version = '8' AND v8.success = 1
SET o.grant_state = 0
WHERE o.grant_type = 3 AND o.grant_state = 2
  AND o.create_time >= v7.installed_on
  AND o.update_time BETWEEN TIMESTAMPADD(SECOND, -1, TIMESTAMPADD(MICROSECOND, -1000 * v8.execution_time, v8.installed_on))
                        AND TIMESTAMPADD(SECOND, 1, v8.installed_on);
