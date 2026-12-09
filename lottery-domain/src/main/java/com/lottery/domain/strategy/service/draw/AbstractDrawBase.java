package com.lottery.domain.strategy.service.draw;

import com.lottery.common.Constants;
import com.lottery.domain.strategy.model.aggregates.StrategyRich;
import com.lottery.domain.strategy.model.req.DrawReq;
import com.lottery.domain.strategy.model.res.DrawResult;
import com.lottery.domain.strategy.model.vo.*;
import com.lottery.domain.strategy.service.algorithm.IDrawAlgorithm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public abstract class AbstractDrawBase extends DrawStrategySupport implements IDrawExec {

    private Logger logger = LoggerFactory.getLogger(AbstractDrawBase.class);

    @Override
    public DrawResult doDrawExec(DrawReq req) {
        StrategyRich strategy = queryStrategyRich(req.getStrategyId());
        String awardId = selectAward(req, strategy);
        if (awardId != null && !strategyRepository.deductStock(req.getStrategyId(), awardId)) {
            awardId = null;
        }
        return buildDrawResult(req.getuId(), req.getStrategyId(), awardId, strategy.getStrategy());
    }

    @Override
    public String selectAward(DrawReq req) {
        return selectAward(req, queryStrategyRich(req.getStrategyId()));
    }

    private String selectAward(DrawReq req, StrategyRich strategy) {
        Long strategyId = req.getStrategyId();
        Integer strategyMode = strategy.getStrategy().getStrategyMode();
        checkAndInitRateData(strategyId, strategyMode, strategy.getStrategyDetailList());
        return drawAlgorithmGroup.get(strategyMode).randomDraw(strategyId, queryExcludeAwardIds(strategyId));
    }

    @Override
    public DrawResult resultForAward(DrawReq req, String awardId) {
        StrategyBriefVO strategy = awardId == null ? null : queryStrategyRich(req.getStrategyId()).getStrategy();
        return buildDrawResult(req.getuId(), req.getStrategyId(), awardId, strategy);
    }

    protected abstract List<String> queryExcludeAwardIds(Long strategyId);

    private void checkAndInitRateData(Long strategyId, Integer strategyMode, List<StrategyDetailBriefVO> strategyDetailList) {

        // Pick the draw algorithm for the strategy mode
        IDrawAlgorithm drawAlgorithm = drawAlgorithmGroup.get(strategyMode);

        // Skip strategies that are already initialised
        if (drawAlgorithm.isExist(strategyId)) {
            return;
        }

        // Build the probability lookup table
        List<AwardRateVO> awardRateInfoList = new ArrayList<>(strategyDetailList.size());
        for (StrategyDetailBriefVO strategyDetail : strategyDetailList) {
            awardRateInfoList.add(new AwardRateVO(strategyDetail.getAwardId(), strategyDetail.getAwardRate()));
        }

        drawAlgorithm.initRateTuple(strategyId, strategyMode, awardRateInfoList);

    }

    private DrawResult buildDrawResult(String uId, Long strategyId, String awardId, StrategyBriefVO strategy) {
        if (null == awardId) {
            logger.info("Draw finished without prize: uId={} strategyId={}", uId, strategyId);
            return new DrawResult(uId, strategyId, Constants.DrawState.FAIL.getCode());
        }

        AwardBriefVO award = super.queryAwardInfoByAwardId(awardId);
        DrawAwardVO drawAwardInfo = new DrawAwardVO(uId, award.getAwardId(), award.getAwardType(), award.getAwardName(), award.getAwardContent());
        drawAwardInfo.setStrategyMode(strategy.getStrategyMode());
        drawAwardInfo.setGrantType(strategy.getGrantType());
        drawAwardInfo.setGrantDate(strategy.getGrantDate());
        logger.info("Draw won: uId={} strategyId={} awardId={} award={}", uId, strategyId, awardId, award.getAwardName());

        return new DrawResult(uId, strategyId, Constants.DrawState.SUCCESS.getCode(), drawAwardInfo);
    }

}
