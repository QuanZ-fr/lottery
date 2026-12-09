package com.lottery.application.messaging;

import com.lottery.domain.activity.ActivityRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Refreshes the remaining stock shown in the back office soon after each participation. Display only: the
 * Redis counter decides whether stock is left, and {@code ActivityStockJob} recomputes the exact value.
 */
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
