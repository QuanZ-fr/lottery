package com.lottery.domain.rule.service.engine.impl;

import com.lottery.domain.rule.model.aggregates.TreeRuleRich;
import com.lottery.domain.rule.model.res.EngineResult;
import com.lottery.domain.rule.model.req.DecisionMatterReq;
import com.lottery.domain.rule.model.vo.TreeNodeVO;
import com.lottery.domain.rule.repository.IRuleRepository;
import com.lottery.domain.rule.service.engine.EngineBase;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

@Service("ruleEngineHandle")
public class RuleEngineHandle extends EngineBase {

    @Resource
    private IRuleRepository ruleRepository;

    @Override
    public EngineResult process(DecisionMatterReq matter) {
        // Rule tree
        TreeRuleRich treeRuleRich = ruleRepository.queryTreeRuleRich(matter.getTreeId());
        if (null == treeRuleRich) {
            throw new RuntimeException("Tree Rule is null!");
        }

        // Decision node
        TreeNodeVO treeNodeInfo = engineDecisionMaker(treeRuleRich, matter);

        // Decision
        return new EngineResult(matter.getUserId(), treeNodeInfo.getTreeId(), treeNodeInfo.getTreeNodeId(), treeNodeInfo.getNodeValue());
    }

}
