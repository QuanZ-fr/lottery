package com.lottery.domain.award;

/**
 * What {@link OrderRepository#deliverOnce} did, known only once its transaction has committed.
 *
 * @param awardType the order's award type
 * @param status whether the prize was delivered now
 */
public record DeliveryResult(AwardType awardType, Status status) {

    public enum Status {
        /** Sent to the provider now. */
        DELIVERED,
        /** An earlier attempt had delivered it; nothing was sent. */
        ALREADY_DELIVERED,
        /** Held for an operator, or its grant date has not come: nothing was sent, the order stays pending. */
        NOT_DUE
    }
}
