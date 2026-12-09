package com.lottery.interfaces.web.admin;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.NewActivity;
import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyAward;
import com.lottery.domain.strategy.StrategyMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A new activity with its awards and strategy. Times are UTC. The checks that need several fields together
 * (rates adding up to 1 or less, known award ids...) are done by {@link NewActivity}.
 */
public record CreateActivityRequest(
        @NotNull @Positive Long activityId,
        @NotBlank @Size(max = 64) String name,
        @Size(max = 128) String description,
        @NotNull LocalDateTime beginTime,
        @NotNull LocalDateTime endTime,
        @NotNull @Positive Integer stock,
        @NotNull @Positive Integer participationsPerUser,
        @NotEmpty @Size(max = 50) List<@Valid AwardRequest> awards,
        @NotNull @Valid StrategyRequest strategy) {

    public record AwardRequest(
            @NotBlank @Size(max = 64) String awardId,
            @NotNull AwardType type,
            @NotBlank @Size(max = 64) String name,
            @Size(max = 128) String content) {}

    public record StrategyRequest(
            @NotNull @Positive Long strategyId,
            @Size(max = 128) String description,
            @NotNull StrategyMode mode,
            @NotEmpty @Size(max = 50) List<@Valid StrategyAwardRequest> awards) {}

    /** @param rate probability of the award, between 0 and 1 with up to six decimals */
    public record StrategyAwardRequest(
            @NotBlank String awardId,
            @NotNull @PositiveOrZero Integer count,

            @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 6)
            BigDecimal rate) {}

    NewActivity toNewActivity(String creator) {
        Map<String, AwardRequest> awardsById =
                awards.stream().collect(Collectors.toMap(AwardRequest::awardId, Function.identity(), (a, b) -> a));
        List<StrategyAward> strategyAwards = strategy.awards().stream()
                .map(award -> new StrategyAward(
                        award.awardId(),
                        awardsById.containsKey(award.awardId())
                                ? awardsById.get(award.awardId()).name()
                                : null,
                        award.count(),
                        award.count(),
                        award.rate()))
                .toList();
        Strategy newStrategy =
                new Strategy(strategy.strategyId(), strategy.description(), strategy.mode(), 1, null, strategyAwards);
        Activity activity = new Activity(
                activityId,
                name,
                description,
                beginTime,
                endTime,
                stock,
                stock,
                participationsPerUser,
                strategy.strategyId(),
                ActivityState.EDITING,
                creator);
        List<Award> newAwards = awards.stream()
                .map(award -> new Award(award.awardId(), award.type(), award.name(), award.content()))
                .toList();
        return new NewActivity(activity, newStrategy, newAwards);
    }
}
