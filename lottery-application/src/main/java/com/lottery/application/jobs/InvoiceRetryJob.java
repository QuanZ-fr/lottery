package com.lottery.application.jobs;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * <p>The counts are of sends started; the Kafka results are counted by {@link LotteryEventPublisher}.
 */
@Component
public class InvoiceRetryJob {

    private static final Logger log = LoggerFactory.getLogger(InvoiceRetryJob.class);

    private final OrderRepository orders;
    private final LotteryEventPublisher events;
    private final LotteryMetrics metrics;

    public InvoiceRetryJob(OrderRepository orders, LotteryEventPublisher events, LotteryMetrics metrics) {
        this.orders = orders;
        this.events = events;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${lottery.jobs.invoice-retry-delay:PT1M}")
    @SchedulerLock(name = "invoiceRetry", lockAtMostFor = "PT10M")
    public void resendInvoices() {
        resend("unpublished", orders.pendingInvoices());
        resend("undelivered", orders.claimUndeliveredInvoices());
    }

    private void resend(String reason, List<Invoice> invoices) {
        if (invoices.isEmpty()) {
            return;
        }
        invoices.forEach(events::publishInvoice);
        metrics.invoicesRetried(reason, invoices.size());
        log.info("Sending {} {} invoices again", invoices.size(), reason);
    }
}
