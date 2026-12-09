package com.lottery.application.process.draw;

import com.lottery.application.process.draw.req.DrawProcessReq;
import com.lottery.application.process.draw.res.DrawProcessResult;
import com.lottery.application.process.draw.res.RuleQuantificationCrowdResult;
import com.lottery.domain.rule.model.req.DecisionMatterReq;

public interface IActivityDrawProcess {

    DrawProcessResult doDrawProcess(DrawProcessReq req);

    RuleQuantificationCrowdResult doRuleQuantificationCrowd(DecisionMatterReq req);

}
