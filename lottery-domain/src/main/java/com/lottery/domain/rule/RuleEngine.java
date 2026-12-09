package com.lottery.domain.rule;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.util.Map;
import java.util.Optional;

/** Walks a rule tree from its root with the user's facts until it reaches a leaf. */
public final class RuleEngine {

    /** Rule keys stored in the tree and the request fact each one reads. */
    private static final Map<String, String> FACTS = Map.of("userAge", "age", "userGender", "gender");

    private final RuleTreeRepository trees;

    public RuleEngine(RuleTreeRepository trees) {
        this.trees = trees;
    }

    /**
     * @return the value of the leaf reached, or empty when a fact is missing or no line matches
     * @throws LotteryException when the tree does not exist
     */
    public Optional<String> decide(long treeId, Map<String, String> facts) {
        RuleTree tree = trees.find(treeId)
                .orElseThrow(() -> new LotteryException(ErrorCode.RULE_TREE_NOT_FOUND, "No rule tree " + treeId));
        RuleTree.Node node = tree.nodes().get(tree.rootNodeId());
        // Bounded by the node count, so a misconfigured cycle cannot loop forever.
        for (int step = 0; node != null && step <= tree.nodes().size(); step++) {
            if (node.leaf()) {
                return Optional.ofNullable(node.value());
            }
            String fact = facts.get(FACTS.getOrDefault(node.ruleKey(), node.ruleKey()));
            if (fact == null) {
                return Optional.empty();
            }
            node = node.lines().stream()
                    .filter(line -> line.operator().test(fact, line.limit()))
                    .findFirst()
                    .map(line -> tree.nodes().get(line.toNodeId()))
                    .orElse(null);
        }
        return Optional.empty();
    }
}
