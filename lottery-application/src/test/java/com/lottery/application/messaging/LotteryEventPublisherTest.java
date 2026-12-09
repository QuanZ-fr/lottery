package com.lottery.application.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

class LotteryEventPublisherTest {

    private static final Invoice INVOICE = new Invoice(7, "alice", "coupon", AwardType.COUPON, "Coupon", "");

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

    private final EventSerializer json = mock(EventSerializer.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @Test
    void sendsOnTheSendPoolSoTheCallerNeverWaitsForKafka() {
        List<Runnable> queued = new ArrayList<>();
        LotteryEventPublisher events = publisher(queued::add);
        when(json.write(any())).thenReturn("{}");
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        events.publishInvoice(INVOICE);
        events.participationTaken(new ParticipationEvent(1, "alice", 9));
        verifyNoInteractions(kafka);

        queued.forEach(Runnable::run);
        verify(kafka).send(eq(Topics.INVOICES), eq("7"), anyString());
        verify(kafka).send(eq(Topics.PARTICIPATIONS), eq("1"), anyString());
        verify(orders).markInvoice("alice", 7, InvoiceState.PUBLISHED);
    }

    @Test
    void aResendCountsOnlyOnceKafkaHasIt() {
        when(json.write(any())).thenReturn("{}");
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Kafka down")))
                .thenReturn(CompletableFuture.completedFuture(null));
        LotteryEventPublisher events = publisher(Runnable::run);

        events.resendInvoice(INVOICE);
        verify(orders, never()).countResend(anyString(), anyLong());

        events.resendInvoice(INVOICE);
        verify(orders).countResend("alice", 7);

        publisher(task -> {
                    throw new RejectedExecutionException("full");
                })
                .resendInvoice(INVOICE);
        verify(orders).countResend("alice", 7);
    }

    @Test
    void aFullSendQueueLeavesTheInvoiceToTheRetryJobAndDropsParticipationEvents() {
        LotteryEventPublisher events = publisher(task -> {
            throw new RejectedExecutionException("full");
        });

        events.publishInvoice(INVOICE);
        events.participationTaken(new ParticipationEvent(1, "alice", 9));

        verifyNoInteractions(kafka, orders);
        assertThat(meters.counter("lottery.invoices.sent", "result", "failed").count())
                .isEqualTo(1);
    }

    private LotteryEventPublisher publisher(Executor sends) {
        return new LotteryEventPublisher(kafka, json, orders, new LotteryMetrics(meters), sends);
    }
}
