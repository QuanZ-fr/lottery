-- Demo data for local runs (lottery.datasource.demo-data=true). Never enabled in production.
INSERT INTO activity (activity_id, activity_name, activity_desc, begin_date_time, end_date_time,
                      stock_count, stock_surplus_count, take_count, strategy_id, state, creator)
VALUES (100001, 'Winter draw', 'Demo activity', '2026-01-01 00:00:00', '2030-12-31 23:59:59', 100, 100, 10, 10001, 5, 'demo'),
       (100002, 'Spring draw', 'Demo activity', '2026-01-01 00:00:00', '2030-12-31 23:59:59', 100, 100, 10, 10001, 5, 'demo');

INSERT INTO strategy (strategy_id, strategy_desc, strategy_mode, grant_type, ext_info)
VALUES (10001, 'Demo strategy', 2, 1, '');

INSERT INTO award (award_id, award_type, award_name, award_content)
VALUES ('1', 1, 'Laptop', 'Code'), ('2', 1, 'Phone', 'Code'), ('3', 1, 'Tablet', 'Code'),
       ('4', 1, 'Earbuds', 'Code'), ('5', 1, 'Book', 'Code');

INSERT INTO strategy_detail (strategy_id, award_id, award_name, award_count, award_surplus_count, award_rate)
VALUES (10001, '1', 'Laptop', 10, 10, 0.05), (10001, '2', 'Phone', 20, 20, 0.15), (10001, '3', 'Tablet', 50, 50, 0.20),
       (10001, '4', 'Earbuds', 100, 100, 0.25), (10001, '5', 'Book', 500, 500, 0.35);

INSERT INTO rule_tree (id, tree_name, tree_desc, tree_root_node_id) VALUES (2110081902, 'Audience rules', 'Chooses the activity by gender and age', 1);
INSERT INTO rule_tree_node (id, tree_id, node_type, node_value, rule_key, rule_desc)
VALUES (1, 2110081902, 1, NULL, 'userGender', 'Gender'), (11, 2110081902, 1, NULL, 'userAge', 'Age'),
       (12, 2110081902, 1, NULL, 'userAge', 'Age'), (111, 2110081902, 2, '100001', NULL, NULL),
       (112, 2110081902, 2, '100002', NULL, NULL), (121, 2110081902, 2, '100001', NULL, NULL),
       (122, 2110081902, 2, '100002', NULL, NULL);
INSERT INTO rule_tree_node_line (id, tree_id, node_id_from, node_id_to, rule_limit_type, rule_limit_value)
VALUES (1, 2110081902, 1, 11, 1, 'man'), (2, 2110081902, 1, 12, 1, 'woman'),
       (3, 2110081902, 11, 111, 3, '25'), (4, 2110081902, 11, 112, 4, '25'),
       (5, 2110081902, 12, 121, 3, '25'), (6, 2110081902, 12, 122, 4, '25');
