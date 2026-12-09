package com.lottery.domain.strategy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Draw rules of an activity: its awards, their probabilities and how prizes are granted.
 *
 * @param grantType how the prize is granted (1 = immediately), kept on each order
 */
public record Strategy(
        long strategyId,
        String description,
        StrategyMode mode,
        int grantType,
        LocalDateTime grantDate,
        List<StrategyAward> awards) {

    public Strategy {
        awards = List.copyOf(awards);
    }

    public BigDecimal totalRate() {
        return awards.stream().map(StrategyAward::rate).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
