package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.strategy.StrategyAward;
import java.math.BigDecimal;

/** Row of {@code strategy_detail}. */
public record StrategyAwardRow(
        String awardId, String awardName, int awardCount, int awardSurplusCount, BigDecimal awardRate) {

    public static StrategyAwardRow of(StrategyAward award) {
        return new StrategyAwardRow(
                award.awardId(), award.awardName(), award.count(), award.surplusCount(), award.rate());
    }

    public StrategyAward toStrategyAward() {
        return new StrategyAward(awardId, awardName, awardCount, awardSurplusCount, awardRate);
    }
}
