package com.lottery.application.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.AwardDelivery;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryResult;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.Acknowledgment;

class InvoiceListenerTest {

    private static final Invoice INVOICE = new Invoice(7, "alice", "coupon", AwardType.COUPON, "Coupon", "");
    private final OrderRepository orders = mock(OrderRepository.class);
    private final EventSerializer serializer = mock(EventSerializer.class);
    private final LotteryMetrics metrics = mock(LotteryMetrics.class);
    private final Acknowledgment ack = mock(Acknowledgment.class);
    private final InvoiceListener listener =
            new InvoiceListener(orders, mock(AwardDelivery.class), serializer, metrics);

    @Test
    void countsNewDeliveriesOnlyAfterTheRepositoryReturns() {
        when(orders.deliverOnce(eq("alice"), eq(7L), eq("coupon"), any()))
                .thenReturn(new DeliveryResult(AwardType.COUPON, DeliveryResult.Status.DELIVERED));

        listener.onInvoice(message(), ack);

        var order = inOrder(orders, metrics, ack);
        order.verify(orders).deliverOnce(eq("alice"), eq(7L), eq("coupon"), any());
        order.verify(metrics).prizeDelivered(AwardType.COUPON);
        order.verify(ack).acknowledge();
    }

    @Test
    void acknowledgesDuplicatesWithoutCountingThemAsNewPrizes() {
        when(orders.deliverOnce(eq("alice"), eq(7L), eq("coupon"), any()))
                .thenReturn(new DeliveryResult(AwardType.COUPON, DeliveryResult.Status.ALREADY_DELIVERED));

        listener.onInvoice(message(), ack);

        verify(ack).acknowledge();
        verifyNoInteractions(metrics);
    }

    @Test
    void acknowledgesAMessageForAHeldOrNotYetDueOrderWithoutCountingIt() {
        when(orders.deliverOnce(eq("alice"), eq(7L), eq("coupon"), any()))
                .thenReturn(new DeliveryResult(AwardType.COUPON, DeliveryResult.Status.NOT_DUE));

        listener.onInvoice(message(), ack);

        verify(ack).acknowledge();
        verifyNoInteractions(metrics);
    }

    @Test
    void deliveryFailureIsNeitherAcknowledgedNorCounted() {
        when(orders.deliverOnce(eq("alice"), eq(7L), eq("coupon"), any()))
                .thenThrow(new IllegalStateException("Commit failed"));

        assertThatThrownBy(() -> listener.onInvoice(message(), ack)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(metrics, ack);
    }

    private ConsumerRecord<String, String> message() {
        when(serializer.read("payload", Invoice.class)).thenReturn(INVOICE);
        return new ConsumerRecord<>(Topics.INVOICES, 0, 0, "7", "payload");
    }
}
