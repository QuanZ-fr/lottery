package com.lottery.domain.award;

/**
 * What {@link OrderRepository#deliverOnce} did, known only once its transaction has committed.
 *
 * @param alreadyDelivered {@code true} if an earlier attempt had delivered the prize and nothing was sent now
 */
public record DeliveryResult(AwardType awardType, boolean alreadyDelivered) {}
