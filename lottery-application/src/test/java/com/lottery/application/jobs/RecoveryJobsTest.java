package com.lottery.application.jobs;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.award.UndeliveredInvoices;
import com.lottery.domain.strategy.DrawReservationRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecoveryJobsTest {
    @Test
    void reservationRecoveryContinuesAfterAFailureAndVisitsTheNextPage() {
        DrawReservationRepository reservations = mock(DrawReservationRepository.class);
        int pageSize = DrawReservationRecoveryJob.PAGE_SIZE;
        when(reservations.expiredReservationIds(0, pageSize)).thenReturn(List.of(1L, 2L));
        when(reservations.expiredReservationIds(2, pageSize)).thenReturn(List.of(3L));
        when(reservations.expiredReservationIds(3, pageSize)).thenReturn(List.of());
        when(reservations.releaseIfExpired(eq(1L), any())).thenThrow(new IllegalStateException("Shard unavailable"));

        new DrawReservationRecoveryJob(reservations, mock(OrderRepository.class)).recoverExpiredReservations();

        verify(reservations).releaseIfExpired(eq(2L), any());
        verify(reservations).releaseIfExpired(eq(3L), any());
    }

    @Test
    void republishesUnpublishedAndUndeliveredInvoicesAndCountsTheHeldOnes() {
        OrderRepository orders = mock(OrderRepository.class);
        LotteryEventPublisher events = mock(LotteryEventPublisher.class);
        LotteryMetrics metrics = mock(LotteryMetrics.class);
        Invoice unpublished = new Invoice(1L, "alice", "voucher", AwardType.COUPON, "Coupon", "");
        Invoice deadLettered = new Invoice(2L, "bob", "voucher", AwardType.COUPON, "Coupon", "");
        Invoice givenUp = new Invoice(3L, "carol", "retired-sku", AwardType.COUPON, "Coupon", "");
        when(orders.pendingInvoices()).thenReturn(List.of(unpublished));
        when(orders.claimUndeliveredInvoices(5))
                .thenReturn(new UndeliveredInvoices(List.of(deadLettered), List.of(givenUp)));

        new InvoiceRetryJob(orders, events, metrics, 5).resendInvoices();

        verify(events).publishInvoice(unpublished);
        verify(events).resendInvoice(deadLettered);
        verify(events, never()).resendInvoice(givenUp);
        verify(metrics).invoicesRetried("unpublished", 1);
        verify(metrics).invoicesRetried("undelivered", 1);
        verify(metrics).invoicesHeld(1);
    }

    @Test
    void undeliveredInvoicesAreStillResentWhenTheUnpublishedOnesCannotBeRead() {
        OrderRepository orders = mock(OrderRepository.class);
        LotteryEventPublisher events = mock(LotteryEventPublisher.class);
        Invoice deadLettered = new Invoice(2L, "bob", "voucher", AwardType.COUPON, "Coupon", "");
        when(orders.pendingInvoices()).thenThrow(new IllegalStateException("Shard unavailable"));
        when(orders.claimUndeliveredInvoices(5)).thenReturn(new UndeliveredInvoices(List.of(deadLettered), List.of()));

        new InvoiceRetryJob(orders, events, mock(LotteryMetrics.class), 5).resendInvoices();

        verify(events).resendInvoice(deadLettered);
    }
}
