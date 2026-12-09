package com.lottery.domain.rule.repository;

import com.lottery.domain.rule.model.aggregates.TreeRuleRich;

public interface IRuleRepository {

    TreeRuleRich queryTreeRuleRich(Long treeId);

}
