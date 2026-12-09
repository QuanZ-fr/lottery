package com.lottery.domain.award;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;

class AwardDeliveryTest {

    private final PrizeFulfillment provider = mock(PrizeFulfillment.class);
    private final AwardDelivery delivery = new AwardDelivery(provider);
    private final DeliveryRequest request = new DeliveryRequest(1L, "user", "a", "Coupon", "10% off");

    @Test
    void sendsDeliverablePrizesToTheProvider() {
        delivery.deliver(AwardType.COUPON, request);
        verify(provider).deliver(AwardType.COUPON, request);
    }

    @Test
    void descriptionPrizesNeedNoDelivery() {
        delivery.deliver(AwardType.DESCRIPTION, request);
        verifyNoInteractions(provider);
    }
}
