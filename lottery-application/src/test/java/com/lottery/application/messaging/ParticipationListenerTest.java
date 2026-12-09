package com.lottery.application.messaging;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.activity.ParticipationRepository;
import java.util.Optional;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.Acknowledgment;
import tools.jackson.databind.json.JsonMapper;

class ParticipationListenerTest {

    @Test
    void legacyParticipationRefreshesTheDisplayFromCommittedTakes() {
        ActivityRepository activities = mock(ActivityRepository.class);
        ParticipationRepository participations = mock(ParticipationRepository.class);
        Acknowledgment ack = mock(Acknowledgment.class);
        var listener = new ParticipationListener(
                activities,
                participations,
                new EventSerializer(JsonMapper.builder().build()));
        Activity activity = mock(Activity.class);
        when(activity.activityId()).thenReturn(7L);
        when(activity.stockCount()).thenReturn(10);
        when(activities.find(7L)).thenReturn(Optional.of(activity));
        when(participations.countTakes(7L)).thenReturn(3L);

        listener.onLegacyParticipation(new ConsumerRecord<>(Topics.LEGACY_PARTICIPATIONS, 0, 0, "7", """
                {"uId":"alice","activityId":7,"stockCount":10,"stockSurplusCount":0}
                """), ack);

        var order = inOrder(activities, ack);
        order.verify(activities).lowerStockSurplus(7L, 7);
        order.verify(ack).acknowledge();
    }
}
