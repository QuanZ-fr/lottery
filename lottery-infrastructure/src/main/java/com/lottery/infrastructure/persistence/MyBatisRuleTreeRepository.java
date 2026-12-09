package com.lottery.infrastructure.persistence;

import com.lottery.domain.rule.RuleOperator;
import com.lottery.domain.rule.RuleTree;
import com.lottery.domain.rule.RuleTreeRepository;
import com.lottery.infrastructure.persistence.mapper.RuleTreeMapper;
import com.lottery.infrastructure.persistence.row.RuleLineRow;
import com.lottery.infrastructure.persistence.row.RuleNodeRow;
import com.lottery.infrastructure.persistence.row.RuleTreeRow;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisRuleTreeRepository implements RuleTreeRepository {

    private final RuleTreeMapper trees;

    public MyBatisRuleTreeRepository(RuleTreeMapper trees) {
        this.trees = trees;
    }

    @Override
    @Cacheable("ruleTrees")
    public Optional<RuleTree> find(long treeId) {
        RuleTreeRow tree = trees.findTree(treeId);
        if (tree == null) {
            return Optional.empty();
        }
        Map<Long, List<RuleTree.Line>> linesByNode = trees.findLines(treeId).stream()
                .collect(Collectors.groupingBy(
                        RuleLineRow::nodeIdFrom,
                        Collectors.mapping(
                                line -> new RuleTree.Line(
                                        line.nodeIdTo(),
                                        RuleOperator.fromCode(line.ruleLimitType()),
                                        line.ruleLimitValue()),
                                Collectors.toList())));
        Map<Long, RuleTree.Node> nodes = trees.findNodes(treeId).stream()
                .map(node -> toNode(node, linesByNode.getOrDefault(node.id(), List.of())))
                .collect(Collectors.toMap(RuleTree.Node::nodeId, Function.identity()));
        return Optional.of(new RuleTree(tree.id(), tree.treeName(), tree.treeRootNodeId(), nodes));
    }

    private static RuleTree.Node toNode(RuleNodeRow node, List<RuleTree.Line> lines) {
        return new RuleTree.Node(node.id(), node.leaf(), node.ruleKey(), node.nodeValue(), lines);
    }
}
