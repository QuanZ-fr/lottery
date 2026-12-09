package com.lottery.domain.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lottery.domain.shared.LotteryException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class PrizeDrawTest {

    private final StrategyRepository strategies = mock(StrategyRepository.class);
    private final PrizeDraw draw = new PrizeDraw(strategies, new DrawAlgorithm(new SplittableRandom(3)));

    @Test
    void leavesOutAwardsWithoutStock() {
        when(strategies.find(1L))
                .thenReturn(Optional.of(new Strategy(
                        1L,
                        "",
                        StrategyMode.OVERALL,
                        GrantType.IMMEDIATE,
                        null,
                        List.of(
                                new StrategyAward("a", "A", 0, 0, new BigDecimal("0.5")),
                                new StrategyAward("b", "B", 5, 5, new BigDecimal("0.5"))))));
        when(strategies.awardsOutOfStock(1L)).thenReturn(Set.of("a"));

        for (int i = 0; i < 100; i++) {
            assertThat(draw.selectAward(1L)).contains("b");
        }
    }

    @Test
    void anAwardThatRanOutMeanwhileIsDrawnAgainOnlyWhenRatesAreShared() {
        List<StrategyAward> awards = List.of(
                new StrategyAward("a", "A", 5, 5, new BigDecimal("0.5")),
                new StrategyAward("b", "B", 5, 5, new BigDecimal("0.5")));
        when(strategies.find(1L))
                .thenReturn(Optional.of(new Strategy(1L, "", StrategyMode.OVERALL, GrantType.IMMEDIATE, null, awards)));
        when(strategies.find(3L))
                .thenReturn(Optional.of(new Strategy(3L, "", StrategyMode.SINGLE, GrantType.IMMEDIATE, null, awards)));
        when(strategies.awardsOutOfStock(1L)).thenReturn(Set.of());

        for (int i = 0; i < 100; i++) {
            assertThat(draw.selectAward(1L, Set.of("a"))).contains("b");
        }
        // Each SINGLE award has its own chance: drawing one that ran out wins nothing.
        assertThat(draw.selectAward(3L, Set.of("a"))).isEmpty();
    }

    @Test
    void unknownStrategyIsAnError() {
        when(strategies.find(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> draw.selectAward(2L)).isInstanceOf(LotteryException.class);
    }
}
