package com.lottery.application.messaging;

import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.award.AwardDelivery;
import com.lottery.domain.award.DeliveryResult;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Delivers won prizes. The order is locked and checked in the database, so a message delivered twice (Kafka
 * guarantees at least once) delivers the prize once. The offset is committed only after the work is done.
 */
@Component
public class InvoiceListener {

    private static final Logger log = LoggerFactory.getLogger(InvoiceListener.class);

    private final OrderRepository orders;
    private final AwardDelivery delivery;
    private final EventSerializer json;
    private final LotteryMetrics metrics;

    public InvoiceListener(
            OrderRepository orders, AwardDelivery delivery, EventSerializer json, LotteryMetrics metrics) {
        this.orders = orders;
        this.delivery = delivery;
        this.json = json;
        this.metrics = metrics;
    }

    @KafkaListener(topics = Topics.INVOICES, groupId = "lottery")
    public void onInvoice(ConsumerRecord<String, String> record, Acknowledgment ack) {
        if (record.value() != null) {
            Invoice invoice = json.read(record.value(), Invoice.class);
            if (invoice.orderId() <= 0
                    || invoice.userId() == null
                    || invoice.userId().isBlank()
                    || invoice.awardId() == null) {
                throw new IllegalArgumentException("Invoice without order, user or award");
            }
            // The prize is read from the order row, not from the message. The result is known once committed.
            DeliveryResult result =
                    orders.deliverOnce(invoice.userId(), invoice.orderId(), invoice.awardId(), delivery::deliver);
            if (result.alreadyDelivered()) {
                log.info("Prize of order {} was already delivered; duplicate message skipped", invoice.orderId());
            } else {
                metrics.prizeDelivered(result.awardType());
                log.info("Prize of order {} delivered", invoice.orderId());
            }
        }
        ack.acknowledge();
    }
}
