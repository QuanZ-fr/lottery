package com.lottery.infrastructure.dao;

import com.lottery.infrastructure.po.RuleTree;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RuleTreeDao {

    /**
     * @param id ID
     */
    RuleTree queryRuleTreeByTreeId(Long id);

    RuleTree queryTreeSummaryInfo(Long treeId);

}
