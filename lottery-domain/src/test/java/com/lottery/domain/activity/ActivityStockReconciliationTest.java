package com.lottery.domain.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lottery.domain.activity.ActivityStock.Counter;
import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.ActivityStockReconciliation.CounterCheck;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActivityStockReconciliationTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final Duration STALE_AFTER = Duration.ofMinutes(10);

    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final ParticipationRepository participations = mock(ParticipationRepository.class);
    private final ActivityStock stock = mock(ActivityStock.class);
    private final StockLedger ledger = mock(StockLedger.class);
    private final Activity activity = Activities.running();
    private final ActivityStockReconciliation reconciliation = new ActivityStockReconciliation(
            activities, participations, stock, ledger, Clock.fixed(NOW, ZoneOffset.UTC), STALE_AFTER);

    @Test
    void confirmsRecordedTakesReleasesMissingOnesAndRefreshesTheDisplay() {
        TakeRef recorded = new TakeRef("alice", 7);
        TakeRef missing = new TakeRef("bob", 8);
        when(stock.inFlightSince(activity.activityId(), NOW.minus(STALE_AFTER))).thenReturn(List.of(recorded, missing));
        when(participations.settleExpiredStock("alice", 7)).thenReturn(true);
        when(participations.countTakes(activity.activityId())).thenReturn(12L);
        when(stock.counter(activity.activityId())).thenReturn(Optional.of(new Counter(13, 1)));

        int remaining = activity.stockCount() - 12;
        assertThat(reconciliation.reconcile(activity))
                .isEqualTo(new ActivityStockReconciliation.Result(1, 1, 0, 0, CounterCheck.CONSISTENT, remaining));
        verify(stock).confirm(activity.activityId(), recorded);
        verify(ledger).confirm(activity.activityId(), recorded);
        verify(stock).giveBack(activity.activityId(), missing);
        verify(ledger).release(activity.activityId(), missing);
        verify(activities).storeStockSurplus(activity.activityId(), remaining);
        verify(stock, never()).discardCounter(anyLong());
    }

    @Test
    void releasesHoldsOfRequestsThatStoppedBeforeRedisCountedTheirUnit() {
        TakeRef orphan = new TakeRef("carol", 9);
        when(participations.staleHolds(activity.activityId(), STALE_AFTER)).thenReturn(List.of(orphan));
        when(stock.counter(activity.activityId())).thenReturn(Optional.empty());

        assertThat(reconciliation.reconcile(activity).holdsReleased()).isEqualTo(1);
        verify(participations).settleExpiredStock("carol", 9);
        verify(stock).giveBack(activity.activityId(), orphan);
    }

    @Test
    void releasesClaimsOfTakesThatWereNeverRecordedAndConfirmsTheOthers() {
        TakeRef recorded = new TakeRef("dave", 10);
        TakeRef abandoned = new TakeRef("erin", 11);
        when(ledger.unconfirmed(activity.activityId(), STALE_AFTER)).thenReturn(List.of(recorded, abandoned));
        when(participations.settleExpiredStock("dave", 10)).thenReturn(true);
        when(stock.counter(activity.activityId())).thenReturn(Optional.empty());

        assertThat(reconciliation.reconcile(activity).claimsReleased()).isEqualTo(1);
        verify(ledger).confirm(activity.activityId(), recorded);
        verify(ledger).release(activity.activityId(), abandoned);
        verify(ledger, never()).release(activity.activityId(), recorded);
    }

    @Test
    void dropsACounterThatCountsFewerUnitsThanTheRecordedParticipations() {
        // For example Redis failed over to a replica that missed the last takes.
        when(participations.countTakes(activity.activityId())).thenReturn(2L);
        when(stock.counter(activity.activityId())).thenReturn(Optional.of(new Counter(1, 0)));

        assertThat(reconciliation.reconcile(activity).counter()).isEqualTo(CounterCheck.BEHIND);
        verify(stock).discardCounter(activity.activityId());
    }

    @Test
    void dropsACounterThatCountsUnitsNeitherRecordedNorInFlight() {
        // Redis lost its set of pending units: the unit of a request that stopped can never be given back.
        when(participations.countTakes(activity.activityId())).thenReturn(0L);
        when(stock.counter(activity.activityId())).thenReturn(Optional.of(new Counter(1, 0)));

        assertThat(reconciliation.reconcile(activity).counter()).isEqualTo(CounterCheck.AHEAD);
        verify(stock).discardCounter(activity.activityId());
    }

    @Test
    void keepsACounterWhoseExtraUnitsAreInFlight() {
        when(participations.countTakes(activity.activityId())).thenReturn(1L);
        when(stock.counter(activity.activityId())).thenReturn(Optional.of(new Counter(3, 2)));

        assertThat(reconciliation.reconcile(activity).counterDiscarded()).isFalse();
        verify(stock, never()).discardCounter(anyLong());
    }
}
