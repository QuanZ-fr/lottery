package com.lottery.application.messaging;

import com.lottery.domain.activity.ActivityRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/** Copies the remaining activity stock from Redis to the database, for the back office and restarts. */
@Component
public class ParticipationListener {

    private final ActivityRepository activities;
    private final EventSerializer json;

    public ParticipationListener(ActivityRepository activities, EventSerializer json) {
        this.activities = activities;
        this.json = json;
    }

    @KafkaListener(topics = Topics.PARTICIPATIONS, groupId = "lottery")
    public void onParticipation(ConsumerRecord<String, String> record, Acknowledgment ack) {
        if (record.value() != null) {
            ParticipationEvent event = json.read(record.value(), ParticipationEvent.class);
            // Only ever lowers the stored value, so old or replayed messages cannot raise it again.
            activities.lowerStockSurplus(event.activityId(), event.remainingStock());
        }
        ack.acknowledge();
    }
}
