package com.lottery.domain.activity;

import com.lottery.domain.award.Award;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyAward;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * An activity to create with its strategy and awards. The constructor checks that they fit together.
 *
 * @throws LotteryException with {@link ErrorCode#INVALID_ACTIVITY} when they do not
 */
public record NewActivity(Activity activity, Strategy strategy, List<Award> awards) {

    public NewActivity {
        awards = List.copyOf(awards);
        require(activity.state() == ActivityState.EDITING, "A new activity starts in state EDITING");
        require(activity.beginTime().isBefore(activity.endTime()), "The activity must begin before it ends");
        require(
                activity.stockCount() > 0 && activity.stockSurplusCount() == activity.stockCount(),
                "Stock must be positive and fully available");
        require(activity.takeCount() > 0, "Each user needs at least one participation");
        require(activity.strategyId() == strategy.strategyId(), "The activity must use the given strategy");

        Set<String> awardIds = awards.stream().map(Award::awardId).collect(Collectors.toSet());
        require(awardIds.size() == awards.size(), "Award ids must be unique");
        Set<String> seen = new HashSet<>();
        for (StrategyAward award : strategy.awards()) {
            require(awardIds.contains(award.awardId()), "Strategy award " + award.awardId() + " is not defined");
            require(seen.add(award.awardId()), "Strategy award " + award.awardId() + " is listed twice");
            require(award.count() >= 0 && award.surplusCount() == award.count(), "Award stock must be fully available");
            require(award.rate().signum() >= 0 && award.rate().scale() <= 6, "Award rates need at most six decimals");
        }
        require(strategy.totalRate().compareTo(BigDecimal.ONE) <= 0, "Award rates must add up to 1 or less");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new LotteryException(ErrorCode.INVALID_ACTIVITY, message);
        }
    }
}
