-- Ids are 64-bit everywhere else.
ALTER TABLE rule_tree_node MODIFY tree_id BIGINT DEFAULT NULL;
