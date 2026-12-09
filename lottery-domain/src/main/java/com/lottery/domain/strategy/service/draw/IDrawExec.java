package com.lottery.domain.strategy.service.draw;

import com.lottery.domain.strategy.model.req.DrawReq;
import com.lottery.domain.strategy.model.res.DrawResult;

public interface IDrawExec {

    DrawResult doDrawExec(DrawReq req);

    String selectAward(DrawReq req);

    DrawResult resultForAward(DrawReq req, String awardId);

}
