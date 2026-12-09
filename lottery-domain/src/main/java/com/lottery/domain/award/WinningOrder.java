package com.lottery.domain.award;

import com.lottery.domain.strategy.Strategy;

/** A won prize, recorded in the user's shard together with the end of the participation. */
public record WinningOrder(long orderId, String userId, long activityId, long takeId, Strategy strategy, Award award) {

    public Invoice invoice() {
        return new Invoice(orderId, userId, award.awardId(), award.type(), award.name(), award.content());
    }
}
