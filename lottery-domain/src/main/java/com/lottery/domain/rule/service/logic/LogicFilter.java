package com.lottery.domain.rule.service.logic;


import com.lottery.domain.rule.model.req.DecisionMatterReq;
import com.lottery.domain.rule.model.vo.TreeNodeLineVO;

import java.util.List;

public interface LogicFilter {

    Long filter(String matterValue, List<TreeNodeLineVO> treeNodeLineInfoList);

    String matterValue(DecisionMatterReq decisionMatter);

}
