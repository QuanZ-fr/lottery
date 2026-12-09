package com.lottery.domain.award;

/** Delivers a won prize: description prizes need nothing, the others go to the prize provider. */
public final class AwardDelivery {

    private final PrizeFulfillment fulfillment;

    public AwardDelivery(PrizeFulfillment fulfillment) {
        this.fulfillment = fulfillment;
    }

    public void deliver(AwardType type, DeliveryRequest request) {
        if (type.needsDelivery()) {
            fulfillment.deliver(type, request);
        }
    }
}
