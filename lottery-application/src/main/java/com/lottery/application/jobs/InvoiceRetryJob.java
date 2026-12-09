package com.lottery.application.jobs;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.award.UndeliveredInvoices;
import java.util.List;
import java.util.function.Consumer;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends invoices again from the orders, which are the source of truth, in every shard:
 *
 * <ul>
 *   <li>never published, or the Kafka send failed (outbox retry);
 *   <li>published over 30 minutes ago but still not delivered: the consumer gave up after its retries and sent
 *       the message to the dead-letter topic (provider down), or the message was lost. Delivery is idempotent,
 *       so sending again is safe; dead-letter messages never need to be replayed by hand.
 * </ul>
 *
 * <p>An order whose invoice reached Kafka again {@code lottery.delivery.max-resends} times without being
 * delivered is not retried forever (resends refused before reaching Kafka do not count): it is
 * held for an operator (for example the provider dropped the award), counted in {@code lottery.invoices.held},
 * and released through the admin API once fixed. Scheduled and manual grants are only sent when due.
 *
 * <p>The counts are of sends started; the Kafka results are counted by {@link LotteryEventPublisher}.
 */
@Component
public class InvoiceRetryJob {

    private static final Logger log = LoggerFactory.getLogger(InvoiceRetryJob.class);

    private final OrderRepository orders;
    private final LotteryEventPublisher events;
    private final LotteryMetrics metrics;
    private final int maxResends;

    public InvoiceRetryJob(
            OrderRepository orders,
            LotteryEventPublisher events,
            LotteryMetrics metrics,
            @Value("${lottery.delivery.max-resends:5}") int maxResends) {
        this.orders = orders;
        this.events = events;
        this.metrics = metrics;
        this.maxResends = maxResends;
    }

    @Scheduled(fixedDelayString = "${lottery.jobs.invoice-retry-delay:PT1M}")
    @SchedulerLock(name = "invoiceRetry", lockAtMostFor = "PT10M")
    public void resendInvoices() {
        // Each part runs even if the other fails, so a shard or order in trouble does not stop all resends.
        try {
            resend("unpublished", orders.pendingInvoices(), events::publishInvoice);
        } catch (RuntimeException e) {
            log.error("Cannot resend unpublished invoices", e);
        }
        try {
            resendUndelivered();
        } catch (RuntimeException e) {
            log.error("Cannot resend undelivered invoices", e);
        }
    }

    private void resendUndelivered() {
        UndeliveredInvoices undelivered = orders.claimUndeliveredInvoices(maxResends);
        resend("undelivered", undelivered.toResend(), events::resendInvoice);
        if (!undelivered.held().isEmpty()) {
            metrics.invoicesHeld(undelivered.held().size());
            undelivered
                    .held()
                    .forEach(invoice -> log.warn(
                            "Prize of order {} still undelivered after {} resends: held for an operator",
                            invoice.orderId(),
                            maxResends));
        }
    }

    private void resend(String reason, List<Invoice> invoices, Consumer<Invoice> send) {
        if (invoices.isEmpty()) {
            return;
        }
        invoices.forEach(send);
        metrics.invoicesRetried(reason, invoices.size());
        log.info("Sending {} {} invoices again", invoices.size(), reason);
    }
}
