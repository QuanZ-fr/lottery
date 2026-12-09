package com.lottery.domain.award;

/** External prize provider. */
public interface PrizeFulfillment {

    /**
     * Returns once the provider confirmed delivery, and throws otherwise so that the delivery is retried.
     * The provider must treat a repeated order id as the same delivery.
     */
    void deliver(AwardType type, DeliveryRequest request);
}
