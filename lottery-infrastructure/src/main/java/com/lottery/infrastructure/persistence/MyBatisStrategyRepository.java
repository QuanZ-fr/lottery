package com.lottery.infrastructure.persistence;

import com.lottery.domain.award.Award;
import com.lottery.domain.strategy.GrantType;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyMode;
import com.lottery.domain.strategy.StrategyRepository;
import com.lottery.infrastructure.persistence.mapper.StrategyMapper;
import com.lottery.infrastructure.persistence.row.AwardRow;
import com.lottery.infrastructure.persistence.row.StrategyAwardRow;
import com.lottery.infrastructure.persistence.row.StrategyRow;
import java.util.Optional;
import java.util.Set;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Repository;

/**
 * Strategies and awards change rarely and are read on every draw, so they are cached for a short time
 * ({@code spring.cache.caffeine.spec}). Stock is always read from the database.
 */
@Repository
public class MyBatisStrategyRepository implements StrategyRepository {

    private final StrategyMapper strategies;

    public MyBatisStrategyRepository(StrategyMapper strategies) {
        this.strategies = strategies;
    }

    @Override
    @Cacheable("strategies")
    public Optional<Strategy> find(long strategyId) {
        StrategyRow row = strategies.findStrategy(strategyId);
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(new Strategy(
                row.strategyId(),
                row.strategyDesc(),
                StrategyMode.fromCode(row.strategyMode()),
                GrantType.fromCode(row.grantType()),
                row.grantDate(),
                strategies.findStrategyAwards(strategyId).stream()
                        .map(StrategyAwardRow::toStrategyAward)
                        .toList()));
    }

    @Override
    public Set<String> awardsOutOfStock(long strategyId) {
        return Set.copyOf(strategies.awardsOutOfStock(strategyId));
    }

    @Override
    @Cacheable("awards")
    public Optional<Award> findAward(String awardId) {
        return Optional.ofNullable(strategies.findAward(awardId)).map(AwardRow::toAward);
    }

    @Override
    public boolean deductStock(long strategyId, String awardId) {
        return strategies.deductStock(strategyId, awardId) == 1;
    }
}
