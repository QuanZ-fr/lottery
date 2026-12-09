package com.lottery.domain.strategy.service.algorithm;

import com.lottery.domain.strategy.model.vo.AwardRateVO;

import java.util.List;

public interface IDrawAlgorithm {

    /**
     * <p>
     * 0.2 = 0 ~ 0.2
     * 0.3 = 0 + 0.2 ~ 0.2 + 0.3 = 0.2 ~ 0.5
     * <p>
     * <p>
     */
    void initRateTuple(Long strategyId,Integer strategyMode, List<AwardRateVO> awardRateInfoList);

     boolean isExist(Long strategyId);

    String randomDraw(Long strategyId, List<String> excludeAwardIds);

}
