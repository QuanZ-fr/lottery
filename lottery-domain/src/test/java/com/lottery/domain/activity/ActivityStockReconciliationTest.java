package com.lottery.domain.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActivityStockReconciliationTest {
    @Test
    void confirmsRecordedTakesReleasesMissingOnesAndRefreshesTheDisplay() {
        ActivityRepository activities = mock(ActivityRepository.class);
        ParticipationRepository participations = mock(ParticipationRepository.class);
        ActivityStock stock = mock(ActivityStock.class);
        Instant now = Instant.parse("2027-01-01T10:00:00Z");
        Duration staleAfter = Duration.ofMinutes(10);
        Activity activity = Activities.running();
        TakeRef recorded = new TakeRef("alice", 7);
        TakeRef missing = new TakeRef("bob", 8);
        when(stock.inFlightSince(activity.activityId(), now.minus(staleAfter))).thenReturn(List.of(recorded, missing));
        when(participations.takeState("alice", 7)).thenReturn(Optional.of(TakeState.UNFINISHED));
        when(participations.countTakes(activity.activityId())).thenReturn(12L);

        ActivityStockReconciliation reconciliation = new ActivityStockReconciliation(
                activities, participations, stock, Clock.fixed(now, ZoneOffset.UTC), staleAfter);

        int remaining = activity.stockCount() - 12;
        assertThat(reconciliation.reconcile(activity))
                .isEqualTo(new ActivityStockReconciliation.Result(1, 1, remaining));
        verify(stock).confirm(activity.activityId(), recorded);
        verify(stock).giveBack(activity.activityId(), missing);
        verify(activities).storeStockSurplus(activity.activityId(), remaining);
    }
}
