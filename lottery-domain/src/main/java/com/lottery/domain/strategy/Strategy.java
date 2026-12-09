package com.lottery.domain.strategy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Draw rules of an activity: its awards, their probabilities and how prizes are granted.
 *
 * @param grantDate when prizes are granted, for {@link GrantType#SCHEDULED} only
 */
public record Strategy(
        long strategyId,
        String description,
        StrategyMode mode,
        GrantType grantType,
        LocalDateTime grantDate,
        List<StrategyAward> awards) {

    public Strategy {
        awards = List.copyOf(awards);
    }

    /** A new strategy whose prizes are granted as soon as they are won. */
    public static Strategy grantedImmediately(
            long strategyId, String description, StrategyMode mode, List<StrategyAward> awards) {
        return new Strategy(strategyId, description, mode, GrantType.IMMEDIATE, null, awards);
    }

    /**
     * Whether a prize won now is delivered without waiting: always for {@link GrantType#IMMEDIATE}, from the grant
     * date for {@link GrantType#SCHEDULED}, never for {@link GrantType#MANUAL} (an operator releases it).
     */
    public boolean grantsAt(LocalDateTime now) {
        return switch (grantType) {
            case IMMEDIATE -> true;
            case SCHEDULED -> grantDate == null || !grantDate.isAfter(now);
            case MANUAL -> false;
        };
    }

    public BigDecimal totalRate() {
        return awards.stream().map(StrategyAward::rate).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
