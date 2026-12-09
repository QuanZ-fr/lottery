package com.lottery.domain.rule.service.engine;

import com.lottery.domain.rule.model.res.EngineResult;
import com.lottery.domain.rule.model.req.DecisionMatterReq;

public interface EngineFilter {

    EngineResult process(final DecisionMatterReq matter);

}
