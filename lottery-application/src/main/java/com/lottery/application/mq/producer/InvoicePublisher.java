package com.lottery.application.mq.producer;

import com.lottery.common.Constants.MQState;
import com.lottery.domain.activity.model.vo.InvoiceVO;
import com.lottery.domain.activity.service.partake.IActivityPartake;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class InvoicePublisher {

    private static final Logger logger = LoggerFactory.getLogger(InvoicePublisher.class);

    private final KafkaProducer producer;
    private final IActivityPartake activityPartake;

    public InvoicePublisher(KafkaProducer producer, IActivityPartake activityPartake) {
        this.producer = producer;
        this.activityPartake = activityPartake;
    }

    public void publish(InvoiceVO invoice) {
        try {
            producer.sendLotteryInvoice(invoice).whenComplete((result, failure) -> {
                if (failure == null) {
                    mark(invoice, MQState.COMPLETE);
                } else {
                    fail(invoice, failure);
                }
            });
        } catch (RuntimeException failure) {
            fail(invoice, failure);
        }
    }

    private void fail(InvoiceVO invoice, Throwable failure) {
        logger.warn("Cannot publish award invoice for order {}", invoice.getOrderId(), failure);
        mark(invoice, MQState.FAIL);
    }

    private void mark(InvoiceVO invoice, MQState state) {
        try {
            activityPartake.updateInvoiceMqState(invoice.getuId(), invoice.getOrderId(), state.getCode());
        } catch (RuntimeException failure) {
            // The pending order stays eligible for the scheduled scan when this write fails.
            logger.error("Cannot mark invoice {} as {}", invoice.getOrderId(), state, failure);
        }
    }
}
