package com.lottery.infrastructure.persistence.row;

/** Row of {@code rule_tree_node}. Node type 1 is a branch, 2 a leaf. */
public record RuleNodeRow(long id, int nodeType, String nodeValue, String ruleKey) {

    public boolean leaf() {
        return nodeType == 2;
    }
}
