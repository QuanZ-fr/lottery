package com.lottery.domain.rule;

import java.util.List;
import java.util.Map;

/** Decision tree that maps a user profile (age, gender...) to an activity id held by a leaf. */
public record RuleTree(long treeId, String name, long rootNodeId, Map<Long, Node> nodes) {

    public RuleTree {
        nodes = Map.copyOf(nodes);
    }

    /**
     * A branch tests the fact named by {@code ruleKey} against its lines; a leaf holds the result in
     * {@code value}.
     */
    public record Node(long nodeId, boolean leaf, String ruleKey, String value, List<Line> lines) {

        public Node {
            lines = List.copyOf(lines);
        }
    }

    /** An edge followed when {@code operator.test(fact, limit)} holds. */
    public record Line(long toNodeId, RuleOperator operator, String limit) {}
}
