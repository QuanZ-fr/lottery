package com.lottery.domain.activity;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.strategy.GrantType;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyAward;
import com.lottery.domain.strategy.StrategyMode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class NewActivityTest {

    private static final List<Award> AWARDS = List.of(new Award("a", AwardType.COUPON, "Coupon", "10% off"));

    @Test
    void acceptsAConsistentActivity() {
        assertThatCode(() ->
                        new NewActivity(Activities.withState(ActivityState.EDITING), strategy("a", "0.000001"), AWARDS))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesRatesAboveOne() {
        assertInvalid(new Strategy(
                10L,
                "",
                StrategyMode.SINGLE,
                GrantType.IMMEDIATE,
                null,
                List.of(
                        new StrategyAward("a", "Coupon", 1, 1, new BigDecimal("0.6")),
                        new StrategyAward("a2", "Coupon", 1, 1, new BigDecimal("0.6")))));
    }

    @Test
    void refusesUnknownAwards() {
        assertInvalid(strategy("missing", "0.5"));
    }

    @Test
    void refusesMoreThanSixDecimals() {
        assertInvalid(strategy("a", "0.0000001"));
    }

    @Test
    void refusesAnActivityNotInEditing() {
        assertThatThrownBy(() -> new NewActivity(Activities.running(), strategy("a", "0.5"), AWARDS))
                .isInstanceOf(LotteryException.class);
    }

    private static Strategy strategy(String awardId, String rate) {
        return new Strategy(
                10L,
                "",
                StrategyMode.SINGLE,
                GrantType.IMMEDIATE,
                null,
                List.of(new StrategyAward(awardId, "Coupon", 5, 5, new BigDecimal(rate))));
    }

    private static void assertInvalid(Strategy strategy) {
        assertThatThrownBy(() -> new NewActivity(Activities.withState(ActivityState.EDITING), strategy, AWARDS))
                .isInstanceOf(LotteryException.class);
    }
}
