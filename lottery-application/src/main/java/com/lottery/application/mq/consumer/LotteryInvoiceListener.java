package com.lottery.application.mq.consumer;

import com.lottery.common.Constants;
import com.lottery.domain.activity.model.vo.InvoiceVO;
import com.lottery.domain.award.repository.IOrderRepository;
import com.lottery.domain.award.model.res.DistributionRes;
import com.lottery.domain.award.service.factory.DistributionGoodsFactory;
import com.lottery.domain.award.service.goods.IDistributionGoods;
import com.lottery.application.mq.EventSerializer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;


/**
 * 中奖发货单监听消息
 */
@Component
public class LotteryInvoiceListener {

    private Logger logger = LoggerFactory.getLogger(LotteryInvoiceListener.class);

    private final DistributionGoodsFactory distributionGoodsFactory;
    private final IOrderRepository orders;
    private final EventSerializer json;

    public LotteryInvoiceListener(DistributionGoodsFactory distributionGoodsFactory, IOrderRepository orders,
                                  EventSerializer json) {
        this.distributionGoodsFactory = distributionGoodsFactory;
        this.orders = orders;
        this.json = json;
    }

    @KafkaListener(topics = "lottery_invoice", groupId = "lottery")
    public void onMessage(ConsumerRecord<?, ?> record, Acknowledgment ack,
                          @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        if (record.value() == null) {
            ack.acknowledge();
            return;
        }

        InvoiceVO invoice = json.read((String) record.value(), InvoiceVO.class);
        if (invoice == null || invoice.getuId() == null || invoice.getuId().trim().isEmpty()
                || invoice.getOrderId() == null || invoice.getAwardId() == null) {
            throw new IllegalArgumentException("Invalid award invoice");
        }

        orders.deliverOnce(invoice.getuId(), invoice.getOrderId(), invoice.getAwardId(), (awardType, goods) -> {
            IDistributionGoods service = distributionGoodsFactory.getDistributionGoodsService(awardType);
            if (service == null) {
                throw new IllegalStateException("Unknown award type " + awardType);
            }
            DistributionRes result = service.doDistribution(goods);
            if (!Constants.AwardState.SUCCESS.getCode().equals(result.getCode())) {
                throw new IllegalStateException("Award delivery failed: " + result.getInfo());
            }
        });

        logger.info("Handled award invoice on {} for order {}", topic, invoice.getOrderId());
        ack.acknowledge();
    }

}
