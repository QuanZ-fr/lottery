package com.lottery.domain.strategy;

import com.lottery.domain.award.Award;
import java.util.Optional;
import java.util.Set;

/** Strategies and award stock in the main database. */
public interface StrategyRepository {

    /** The strategy as configured. May be served from a short-lived cache, so its stock counts can be stale. */
    Optional<Strategy> find(long strategyId);

    /** Awards of the strategy with no stock left, read from the database. */
    Set<String> awardsOutOfStock(long strategyId);

    Optional<Award> findAward(String awardId);

    /** Takes one unit of award stock; returns {@code false} when none is left. */
    boolean deductStock(long strategyId, String awardId);
}
