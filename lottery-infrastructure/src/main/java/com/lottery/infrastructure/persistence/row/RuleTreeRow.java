package com.lottery.infrastructure.persistence.row;

/** Row of {@code rule_tree}. */
public record RuleTreeRow(long id, String treeName, long treeRootNodeId) {}
