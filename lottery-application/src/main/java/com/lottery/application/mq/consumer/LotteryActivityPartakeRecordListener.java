package com.lottery.application.mq.consumer;

import com.lottery.application.mq.producer.KafkaProducer;
import com.lottery.domain.activity.model.vo.ActivityPartakeRecordVO;
import com.lottery.domain.activity.service.partake.IActivityPartake;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import com.lottery.application.mq.EventSerializer;

/**
 * Copies the remaining activity stock from Redis to the database after each participation.
 * <p>
 * The update only lowers the stored stock, so replaying an old message cannot raise it again.
 */
@Component
public class LotteryActivityPartakeRecordListener {

    private final IActivityPartake activityPartake;
    private final EventSerializer json;

    public LotteryActivityPartakeRecordListener(IActivityPartake activityPartake, EventSerializer json) {
        this.activityPartake = activityPartake;
        this.json = json;
    }

    @KafkaListener(topics = KafkaProducer.TOPIC_ACTIVITY_PARTAKE, groupId = "lottery")
    public void onMessage(ConsumerRecord<String, String> record, Acknowledgment ack) {
        if (record.value() != null) {
            activityPartake.updateActivityStock(json.read(record.value(), ActivityPartakeRecordVO.class));
        }
        ack.acknowledge();
    }

}
