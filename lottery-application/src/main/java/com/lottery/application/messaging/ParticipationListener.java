package com.lottery.application.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.activity.ParticipationRepository;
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
    private final ParticipationRepository participations;
    private final EventSerializer json;

    public ParticipationListener(
            ActivityRepository activities, ParticipationRepository participations, EventSerializer json) {
        this.activities = activities;
        this.participations = participations;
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

    @KafkaListener(
            topics = Topics.LEGACY_PARTICIPATIONS,
            groupId = "lottery",
            autoStartup = "${lottery.kafka.legacy-topics-enabled:false}")
    public void onLegacyParticipation(ConsumerRecord<String, String> record, Acknowledgment ack) {
        if (record.value() != null) {
            LegacyParticipation event = json.read(record.value(), LegacyParticipation.class);
            if (event.activityId() <= 0) {
                throw new IllegalArgumentException("Participation without an activity");
            }
            // Old snapshots can lag or be inconsistent; recompute the displayed stock from recorded takes.
            activities.find(event.activityId()).ifPresent(activity -> {
                long used = participations.countTakes(activity.activityId());
                int remaining = (int) Math.max(0, activity.stockCount() - used);
                activities.lowerStockSurplus(activity.activityId(), remaining);
            });
        }
        ack.acknowledge();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record LegacyParticipation(long activityId) {}
}
