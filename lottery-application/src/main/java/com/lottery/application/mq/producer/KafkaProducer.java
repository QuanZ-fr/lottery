package com.lottery.application.mq.producer;

import com.lottery.domain.activity.model.vo.ActivityPartakeRecordVO;
import com.lottery.domain.activity.model.vo.InvoiceVO;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;
import com.lottery.application.mq.EventSerializer;

import java.util.concurrent.CompletableFuture;

/**
 * Publishes domain events as JSON strings.
 */
@Component
public class KafkaProducer {

    /** Award invoices waiting for delivery, keyed by order id. */
    public static final String TOPIC_INVOICE = "lottery_invoice";

    /** Successful participations, used to sync the activity stock asynchronously. */
    public static final String TOPIC_ACTIVITY_PARTAKE = "lottery_activity_partake";

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final EventSerializer json;

    public KafkaProducer(KafkaTemplate<String, Object> kafkaTemplate, EventSerializer json) {
        this.kafkaTemplate = kafkaTemplate;
        this.json = json;
    }

    public CompletableFuture<SendResult<String, Object>> sendLotteryInvoice(InvoiceVO invoice) {
        // Keyed by order id so every retry of one order lands on the same partition, in order.
        return kafkaTemplate.send(TOPIC_INVOICE, String.valueOf(invoice.getOrderId()), json.write(invoice));
    }

    public CompletableFuture<SendResult<String, Object>> sendLotteryActivityPartakeRecord(ActivityPartakeRecordVO record) {
        return kafkaTemplate.send(TOPIC_ACTIVITY_PARTAKE, String.valueOf(record.getActivityId()), json.write(record));
    }
}
