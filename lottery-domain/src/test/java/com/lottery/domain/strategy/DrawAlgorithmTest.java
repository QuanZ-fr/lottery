package com.lottery.domain.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class DrawAlgorithmTest {

    private static final int DRAWS = 200_000;

    @Test
    void singleModeFollowsTheConfiguredRates() {
        Map<String, Integer> wins = drawMany(strategy(StrategyMode.SINGLE, "0.10", "0.30"), Set.of());

        assertThat(share(wins, "a")).isCloseTo(0.10, within(0.005));
        assertThat(share(wins, "b")).isCloseTo(0.30, within(0.005));
        assertThat(share(wins, null)).isCloseTo(0.60, within(0.005));
    }

    @Test
    void rateBelowOnePercentIsHonoured() {
        Map<String, Integer> wins = drawMany(strategy(StrategyMode.SINGLE, "0.005", "0"), Set.of());

        assertThat(share(wins, "a")).isCloseTo(0.005, within(0.001));
        assertThat(wins).doesNotContainKey("b");
    }

    @Test
    void singleModeWinsNothingWhenTheDrawnAwardIsUnavailable() {
        Map<String, Integer> wins = drawMany(strategy(StrategyMode.SINGLE, "0.5", "0.5"), Set.of("a"));

        assertThat(wins).doesNotContainKey("a");
        assertThat(share(wins, null)).isCloseTo(0.5, within(0.005));
    }

    @Test
    void overallModeSpreadsTheRatesOverTheAvailableAwards() {
        Map<String, Integer> wins = drawMany(strategy(StrategyMode.OVERALL, "0.2", "0.2"), Set.of("a"));

        assertThat(share(wins, "b")).isEqualTo(1.0);
    }

    @Test
    void overallModeWinsNothingWhenEverythingIsUnavailable() {
        DrawAlgorithm algorithm = new DrawAlgorithm(new SplittableRandom(1));

        assertThat(algorithm.pick(strategy(StrategyMode.OVERALL, "0.5", "0.5"), Set.of("a", "b")))
                .isEmpty();
    }

    private static Map<String, Integer> drawMany(Strategy strategy, Set<String> unavailable) {
        DrawAlgorithm algorithm = new DrawAlgorithm(new SplittableRandom(42));
        Map<String, Integer> wins = new HashMap<>();
        for (int i = 0; i < DRAWS; i++) {
            Optional<String> award = algorithm.pick(strategy, unavailable);
            wins.merge(award.orElse(null), 1, Integer::sum);
        }
        return wins;
    }

    private static double share(Map<String, Integer> wins, String awardId) {
        return wins.getOrDefault(awardId, 0) / (double) DRAWS;
    }

    private static Strategy strategy(StrategyMode mode, String rateA, String rateB) {
        return new Strategy(
                1L,
                "",
                mode,
                GrantType.IMMEDIATE,
                null,
                List.of(
                        new StrategyAward("a", "A", 10, 10, new BigDecimal(rateA)),
                        new StrategyAward("b", "B", 10, 10, new BigDecimal(rateB))));
    }
}
