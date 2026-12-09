package com.lottery.domain.strategy.service.algorithm.impl;

import com.lottery.common.Constants;
import com.lottery.domain.strategy.annotation.Strategy;
import com.lottery.domain.strategy.service.algorithm.BaseAlgorithm;
import org.springframework.stereotype.Component;

import java.util.List;

@Component("singleRateRandomDrawAlgorithm")
@Strategy(strategyMode = Constants.StrategyMode.SINGLE)
public class SingleRateRandomDrawAlgorithm extends BaseAlgorithm {

    @Override
    public String randomDraw(Long strategyId, List<String> excludeAwardIds) {

        // Lookup table of the strategy
        String[] rateTuple = super.rateTupleMap.get(strategyId);
        assert rateTuple != null;

        // Random index
        int randomVal = this.generateSecureRandomIntCode(100);
        int idx = super.hashIdx(randomVal);

        String awardId = rateTuple[idx];

        // The drawn award is out of stock or excluded: no prize
        if (excludeAwardIds.contains(awardId)) {
            return null;
        }

        return awardId;
    }

}
