package com.lottery.domain.strategy;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.util.Optional;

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
        return algorithm.pick(strategy(strategyId), strategies.awardsOutOfStock(strategyId));
    }
}
