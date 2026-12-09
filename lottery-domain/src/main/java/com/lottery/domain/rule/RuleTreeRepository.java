package com.lottery.domain.rule;

import java.util.Optional;

public interface RuleTreeRepository {

    Optional<RuleTree> find(long treeId);
}
