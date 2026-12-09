package com.lottery.domain.award;

/**
 * An order as shown to operators. The award type is text, so that an order with a type this version does not
 * know can still be listed and found.
 */
public record OrderView(
        long orderId,
        String userId,
        String awardId,
        String awardName,
        String awardType,
        GrantState grantState,
        int deliveryResends) {}
