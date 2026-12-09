package com.lottery.infrastructure.persistence.row;

/** Row of {@code rule_tree_node_line}. */
public record RuleLineRow(long nodeIdFrom, long nodeIdTo, int ruleLimitType, String ruleLimitValue) {}
