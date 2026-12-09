package com.lottery.domain.strategy;

import java.math.BigDecimal;

/**
 * An award of a strategy.
 *
 * @param rate probability between 0 and 1, with up to six decimals (0.000001 = one in a million)
 */
public record StrategyAward(String awardId, String awardName, int count, int surplusCount, BigDecimal rate) {

    /** A new award whose whole stock is still available. */
    public static StrategyAward withFullStock(String awardId, String awardName, int count, BigDecimal rate) {
        return new StrategyAward(awardId, awardName, count, count, rate);
    }
}
