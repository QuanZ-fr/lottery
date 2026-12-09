package com.lottery.application.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
            deliver(invoice.orderId(), invoice.userId(), invoice.awardId());
        }
        ack.acknowledge();
    }

    @KafkaListener(
            topics = Topics.LEGACY_INVOICES,
            groupId = "lottery",
            autoStartup = "${lottery.kafka.legacy-topics-enabled:false}")
    public void onLegacyInvoice(ConsumerRecord<String, String> record, Acknowledgment ack) {
        if (record.value() != null) {
            LegacyInvoice invoice = json.read(record.value(), LegacyInvoice.class);
            deliver(invoice.orderId(), invoice.uId(), invoice.awardId());
        }
        ack.acknowledge();
    }

    private void deliver(long orderId, String userId, String awardId) {
        if (orderId <= 0 || userId == null || userId.isBlank() || awardId == null || awardId.isBlank()) {
            throw new IllegalArgumentException("Invoice without order, user or award");
        }
        DeliveryResult result = orders.deliverOnce(userId, orderId, awardId, delivery::deliver);
        switch (result.status()) {
            case DELIVERED -> {
                metrics.prizeDelivered(result.awardType());
                log.info("Prize of order {} delivered", orderId);
            }
            case ALREADY_DELIVERED ->
                log.info("Prize of order {} was already delivered; duplicate message skipped", orderId);
            // Its invoice is published again once due, or when an operator releases it.
            case NOT_DUE -> log.info("Prize of order {} is held or not due yet; message skipped", orderId);
        }
    }

    /** Prize details are loaded from the order, including for old messages with a numeric award type. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record LegacyInvoice(long orderId, String uId, String awardId) {}
}
