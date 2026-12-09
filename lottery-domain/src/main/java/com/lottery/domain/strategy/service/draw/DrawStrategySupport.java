package com.lottery.domain.strategy.service.draw;

import com.lottery.domain.strategy.model.aggregates.StrategyRich;
import com.lottery.domain.strategy.model.vo.AwardBriefVO;
import com.lottery.domain.strategy.repository.IStrategyRepository;

import jakarta.annotation.Resource;

public class DrawStrategySupport extends DrawConfig{

    @Resource
    protected IStrategyRepository strategyRepository;

    protected StrategyRich queryStrategyRich(Long strategyId){
        return strategyRepository.queryStrategyRich(strategyId);
    }

    protected AwardBriefVO queryAwardInfoByAwardId(String awardId){
        return strategyRepository.queryAwardInfo(awardId);
    }

}
