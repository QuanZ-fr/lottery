package com.lottery.application.messaging;

import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes domain events. Sending is asynchronous: the draw response does not wait for Kafka.
 *
 * <p>Invoices use the order row as an outbox: the send result is written back to the order, and
 * {@code InvoiceRetryJob} republishes orders whose invoice failed or was never sent.
 */
@Component
public class LotteryEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LotteryEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final EventSerializer json;
    private final OrderRepository orders;

    private final LotteryMetrics metrics;

    public LotteryEventPublisher(
            KafkaTemplate<String, String> kafka, EventSerializer json, OrderRepository orders, LotteryMetrics metrics) {
        this.kafka = kafka;
        this.json = json;
        this.orders = orders;
        this.metrics = metrics;
    }

    public void publishInvoice(Invoice invoice) {
        try {
            // Keyed by order id: every retry of one order lands on the same partition, in order.
            kafka.send(Topics.INVOICES, String.valueOf(invoice.orderId()), json.write(invoice))
                    .whenComplete((result, failure) -> {
                        if (failure == null) {
                            metrics.invoiceSent(true);
                            mark(invoice, InvoiceState.PUBLISHED);
                        } else {
                            failed(invoice, failure);
                        }
                    });
        } catch (RuntimeException failure) {
            failed(invoice, failure);
        }
    }

    /** Best effort: the event only refreshes the displayed stock sooner; reconciliation corrects it anyway. */
    public void participationTaken(ParticipationEvent event) {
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

    private void mark(Invoice invoice, InvoiceState state) {
        try {
            orders.markInvoice(invoice.userId(), invoice.orderId(), state);
        } catch (RuntimeException failure) {
            // The order stays pending, so the retry job picks it up later.
            log.error("Cannot mark invoice of order {} as {}", invoice.orderId(), state, failure);
        }
    }
}
