package com.lottery.application.config;

import com.lottery.domain.activity.ActivityLifecycle;
import com.lottery.domain.activity.ActivityParticipation;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.activity.ActivityStock;
import com.lottery.domain.activity.ActivityStockReconciliation;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.award.AwardDelivery;
import com.lottery.domain.award.PrizeFulfillment;
import com.lottery.domain.rule.RuleEngine;
import com.lottery.domain.rule.RuleTreeRepository;
import com.lottery.domain.shared.IdGenerator;
import com.lottery.domain.shared.SnowflakeIdGenerator;
import com.lottery.domain.strategy.DrawAlgorithm;
import com.lottery.domain.strategy.PrizeDraw;
import com.lottery.domain.strategy.StrategyRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Creates the domain services. The domain module has no Spring dependency, so its classes are wired here
 * rather than annotated.
 */
@Configuration(proxyBeanMethods = false)
public class DomainConfiguration {

    /** All times are UTC; tests replace this bean to control time. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    IdGenerator idGenerator(@Value("${lottery.ids.worker-id:0}") long workerId) {
        return new SnowflakeIdGenerator(workerId);
    }

    @Bean
    PrizeDraw prizeDraw(StrategyRepository strategies) {
        // SecureRandom: draw results must not be predictable from earlier ones.
        return new PrizeDraw(strategies, new DrawAlgorithm(new SecureRandom()));
    }

    @Bean
    ActivityParticipation activityParticipation(
            ActivityRepository activities,
            ParticipationRepository participations,
            ActivityStock stock,
            IdGenerator ids,
            Clock clock) {
        return new ActivityParticipation(activities, participations, stock, ids, clock);
    }

    @Bean
    ActivityStockReconciliation activityStockReconciliation(
            ActivityRepository activities,
            ParticipationRepository participations,
            ActivityStock stock,
            Clock clock,
            @Value("${lottery.stock.stale-after:PT10M}") Duration staleAfter) {
        return new ActivityStockReconciliation(activities, participations, stock, clock, staleAfter);
    }

    @Bean
    ActivityLifecycle activityLifecycle(ActivityRepository activities) {
        return new ActivityLifecycle(activities);
    }

    @Bean
    RuleEngine ruleEngine(RuleTreeRepository trees) {
        return new RuleEngine(trees);
    }

    @Bean
    AwardDelivery awardDelivery(PrizeFulfillment fulfillment) {
        return new AwardDelivery(fulfillment);
    }
}
