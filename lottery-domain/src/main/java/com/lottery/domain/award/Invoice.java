package com.lottery.domain.award;

/** Message asking for the delivery of a won prize. Published to Kafka, keyed by order id. */
public record Invoice(
        long orderId, String userId, String awardId, AwardType awardType, String awardName, String awardContent) {}
