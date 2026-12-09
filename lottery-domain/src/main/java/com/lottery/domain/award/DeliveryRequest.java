package com.lottery.domain.award;

/** What the prize provider needs to deliver one won prize. The order id is the idempotency key. */
public record DeliveryRequest(long orderId, String userId, String awardId, String awardName, String awardContent) {}
