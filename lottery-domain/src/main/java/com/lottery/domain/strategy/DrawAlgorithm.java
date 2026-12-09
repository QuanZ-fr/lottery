package com.lottery.domain.strategy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Picks an award by probability. Rates are compared as exact decimals, so a rate of 0.000001 is honoured.
 */
public final class DrawAlgorithm {

    private static final int SCALE = 1_000_000;

    private final RandomGenerator random;

    public DrawAlgorithm(RandomGenerator random) {
        this.random = random;
    }

    /**
     * @param unavailable awards that cannot be won, usually because they are out of stock
     * @return the drawn award, or empty when the draw wins nothing
     */
    public Optional<String> pick(Strategy strategy, Set<String> unavailable) {
        return switch (strategy.mode()) {
            case SINGLE -> pickSingle(strategy.awards(), unavailable);
            case OVERALL -> pickOverall(strategy.awards(), unavailable);
        };
    }

    private Optional<String> pickSingle(List<StrategyAward> awards, Set<String> unavailable) {
        // A point in [0, 1): the awards cover consecutive ranges; the part above their total wins nothing.
        long point = random.nextLong(SCALE);
        return walk(awards, point).filter(awardId -> !unavailable.contains(awardId));
    }

    private Optional<String> pickOverall(List<StrategyAward> awards, Set<String> unavailable) {
        List<StrategyAward> available = awards.stream()
                .filter(award -> !unavailable.contains(award.awardId()))
                .toList();
        long total = available.stream().mapToLong(award -> units(award.rate())).sum();
        if (total == 0) {
            return Optional.empty();
        }
        return walk(available, random.nextLong(total));
    }

    private static Optional<String> walk(List<StrategyAward> awards, long point) {
        long upper = 0;
        for (StrategyAward award : awards) {
            upper += units(award.rate());
            if (point < upper) {
                return Optional.of(award.awardId());
            }
        }
        return Optional.empty();
    }

    private static long units(BigDecimal rate) {
        return rate.movePointRight(6).longValueExact();
    }
}
