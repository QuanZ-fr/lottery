package com.lottery.application.worker;

import com.lottery.application.mq.producer.InvoicePublisher;
import com.lottery.domain.activity.model.vo.InvoiceVO;
import com.lottery.domain.activity.service.partake.IActivityPartake;
import com.lottery.domain.support.sharding.ShardRouter;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Republishes award invoices whose Kafka send failed or never happened (outbox retry).
 * Scans every table of every user database.
 */
@Component
public class InvoiceRetryJob {

    private static final Logger logger = LoggerFactory.getLogger(InvoiceRetryJob.class);

    private final IActivityPartake activityPartake;
    private final InvoicePublisher invoicePublisher;
    private final ShardRouter shards;

    public InvoiceRetryJob(IActivityPartake activityPartake, InvoicePublisher invoicePublisher, ShardRouter shards) {
        this.activityPartake = activityPartake;
        this.invoicePublisher = invoicePublisher;
        this.shards = shards;
    }

    @Scheduled(fixedDelayString = "${lottery.jobs.invoice-retry-delay:PT1M}")
    @SchedulerLock(name = "invoiceRetry", lockAtMostFor = "PT10M")
    public void republishPendingInvoices() {
        int republished = 0;
        for (int database = 1; database <= shards.databaseCount(); database++) {
            for (int table = 0; table < shards.tableCount(); table++) {
                List<InvoiceVO> pending = activityPartake.scanInvoiceMqState(database, table);
                pending.forEach(invoicePublisher::publish);
                republished += pending.size();
            }
        }
        if (republished > 0) {
            logger.info("Republished {} pending award invoices", republished);
        }
    }
}
