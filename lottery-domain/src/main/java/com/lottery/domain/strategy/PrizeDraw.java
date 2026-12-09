package com.lottery.domain.strategy;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** Draws an award of a strategy, leaving out awards that are out of stock. */
public final class PrizeDraw {

    private final StrategyRepository strategies;
    private final DrawAlgorithm algorithm;

    public PrizeDraw(StrategyRepository strategies, DrawAlgorithm algorithm) {
        this.strategies = strategies;
        this.algorithm = algorithm;
    }

    public Strategy strategy(long strategyId) {
        return strategies
                .find(strategyId)
                .orElseThrow(() -> new LotteryException(ErrorCode.STRATEGY_NOT_FOUND, "No strategy " + strategyId));
    }

    /** The award drawn, or empty when the draw wins nothing. Does not take any stock. */
    public Optional<String> selectAward(long strategyId) {
        return selectAward(strategyId, Set.of());
    }

    /**
     * Draws again after the award drawn ran out before its stock could be taken ({@code soldOutMeanwhile}).
     * With {@link StrategyMode#OVERALL} the rates are shared among the awards in stock, so the draw is repeated
     * without them. With {@link StrategyMode#SINGLE} each award has its own rate and drawing one out of stock
     * wins nothing, so there is no second draw.
     */
    public Optional<String> selectAward(long strategyId, Set<String> soldOutMeanwhile) {
        Strategy strategy = strategy(strategyId);
        if (!soldOutMeanwhile.isEmpty() && strategy.mode() == StrategyMode.SINGLE) {
            return Optional.empty();
        }
        Set<String> unavailable = new HashSet<>(strategies.awardsOutOfStock(strategyId));
        unavailable.addAll(soldOutMeanwhile);
        return algorithm.pick(strategy, unavailable);
    }
}
