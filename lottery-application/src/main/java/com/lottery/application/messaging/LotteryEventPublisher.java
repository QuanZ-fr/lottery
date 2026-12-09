package com.lottery.application.messaging;

import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderRepository;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes domain events from a small pool of its own threads: the draw response never waits for Kafka, even
 * when the producer blocks on missing metadata or a full buffer ({@code max.block.ms}). When the pool's queue is
 * full (Kafka down for a while), events are not queued further:
 *
 * <ul>
 *   <li>invoices use the order row as an outbox: the send result is written back to the order, and
 *       {@code InvoiceRetryJob} publishes orders whose invoice failed or was never sent;
 *   <li>participation events only refresh the displayed stock sooner and are dropped.
 * </ul>
 */
@Component
public class LotteryEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LotteryEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final EventSerializer json;
    private final OrderRepository orders;

    private final LotteryMetrics metrics;
    private final Executor sends;

    public LotteryEventPublisher(
            KafkaTemplate<String, String> kafka,
            EventSerializer json,
            OrderRepository orders,
            LotteryMetrics metrics,
            @Qualifier(KafkaConfiguration.EVENT_SENDS) Executor sends) {
        this.kafka = kafka;
        this.json = json;
        this.orders = orders;
        this.metrics = metrics;
        this.sends = sends;
    }

    public void publishInvoice(Invoice invoice) {
        submitInvoice(invoice, false);
    }

    /** Sends again the invoice of an order not delivered yet; the resend is counted once Kafka has it. */
    public void resendInvoice(Invoice invoice) {
        submitInvoice(invoice, true);
    }

    private void submitInvoice(Invoice invoice, boolean resend) {
        try {
            sends.execute(() -> sendInvoice(invoice, resend));
        } catch (RejectedExecutionException full) {
            // Not marked failed: that would be one more write on the request thread. The order stays unpublished.
            metrics.invoiceSent(false);
            log.warn("Invoice of order {} not sent now: too many sends waiting", invoice.orderId());
        }
    }

    /** Best effort: the event only refreshes the displayed stock sooner; reconciliation corrects it anyway. */
    public void participationTaken(ParticipationEvent event) {
        try {
            sends.execute(() -> sendParticipation(event));
        } catch (RejectedExecutionException full) {
            log.debug("Participation event of activity {} dropped: too many sends waiting", event.activityId());
        }
    }

    private void sendInvoice(Invoice invoice, boolean resend) {
        try {
            // Keyed by order id: every retry of one order lands on the same partition, in order.
            kafka.send(Topics.INVOICES, String.valueOf(invoice.orderId()), json.write(invoice))
                    .whenComplete((result, failure) -> {
                        if (failure == null) {
                            metrics.invoiceSent(true);
                            mark(invoice, InvoiceState.PUBLISHED);
                            if (resend) {
                                countResend(invoice);
                            }
                        } else {
                            failed(invoice, failure);
                        }
                    });
        } catch (RuntimeException failure) {
            failed(invoice, failure);
        }
    }

    private void sendParticipation(ParticipationEvent event) {
        try {
            kafka.send(Topics.PARTICIPATIONS, String.valueOf(event.activityId()), json.write(event))
                    .exceptionally(failure -> {
                        log.warn("Cannot publish participation in activity {}", event.activityId(), failure);
                        return null;
                    });
        } catch (RuntimeException failure) {
            log.warn("Cannot publish participation in activity {}", event.activityId(), failure);
        }
    }

    private void failed(Invoice invoice, Throwable failure) {
        metrics.invoiceSent(false);
        log.warn("Cannot publish invoice of order {}", invoice.orderId(), failure);
        mark(invoice, InvoiceState.FAILED);
    }

    private void countResend(Invoice invoice) {
        try {
            orders.countResend(invoice.userId(), invoice.orderId());
        } catch (RuntimeException failure) {
            // One resend not counted: the order is only held a cycle later.
            log.warn("Cannot count the resend of order {}", invoice.orderId(), failure);
        }
    }

    private void mark(Invoice invoice, InvoiceState state) {
        try {
            orders.markInvoice(invoice.userId(), invoice.orderId(), state);
        } catch (RuntimeException failure) {
            // The order stays pending, so the retry job picks it up later.
            log.error("Cannot mark invoice of order {} as {}", invoice.orderId(), state, failure);
        }
    }
}
