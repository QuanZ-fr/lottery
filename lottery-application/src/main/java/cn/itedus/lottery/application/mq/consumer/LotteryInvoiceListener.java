package cn.itedus.lottery.application.mq.consumer;

import cn.hutool.core.lang.Assert;
import cn.itedus.lottery.common.Constants;
import cn.itedus.lottery.domain.activity.model.vo.InvoiceVO;
import cn.itedus.lottery.domain.award.repository.IOrderRepository;
import cn.itedus.lottery.domain.award.model.res.DistributionRes;
import cn.itedus.lottery.domain.award.service.factory.DistributionGoodsFactory;
import cn.itedus.lottery.domain.award.service.goods.IDistributionGoods;
import com.alibaba.fastjson.JSON;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * @description: 中奖发货单监听消息
 * @author: 小傅哥，微信：fustack
 * @date: 2021/10/30
 * @github: https://github.com/fuzhengwei
 * @Copyright: 公众号：bugstack虫洞栈 | 博客：https://bugstack.cn - 沉淀、分享、成长，让自己和他人都能有所收获！
 */
@Component
public class LotteryInvoiceListener {

    private Logger logger = LoggerFactory.getLogger(LotteryInvoiceListener.class);

    @Resource
    private DistributionGoodsFactory distributionGoodsFactory;

    @Resource
    private IOrderRepository orders;

    @KafkaListener(topics = "lottery_invoice", groupId = "lottery")
    public void onMessage(ConsumerRecord<?, ?> record, Acknowledgment ack,
                          @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        if (record.value() == null) {
            ack.acknowledge();
            return;
        }

        InvoiceVO invoice = JSON.parseObject((String) record.value(), InvoiceVO.class);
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
            Assert.isTrue(Constants.AwardState.SUCCESS.getCode().equals(result.getCode()), result.getInfo());
        });

        logger.info("Handled award invoice on {} for order {}", topic, invoice.getOrderId());
        ack.acknowledge();
    }
}
