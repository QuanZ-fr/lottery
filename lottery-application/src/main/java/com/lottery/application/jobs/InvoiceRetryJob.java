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

/** Republishes invoices whose Kafka send failed or never happened (outbox retry), from every shard. */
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
    public void republishPendingInvoices() {
        List<Invoice> pending = orders.pendingInvoices();
        pending.forEach(events::publishInvoice);
        if (!pending.isEmpty()) {
            metrics.invoicesRepublished(pending.size());
            log.info("Republished {} pending invoices", pending.size());
        }
    }
}
