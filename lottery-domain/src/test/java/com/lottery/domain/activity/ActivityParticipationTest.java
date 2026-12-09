package com.lottery.domain.activity;

import static com.lottery.domain.activity.Activities.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ActivityParticipationTest {

    private static final String USER = "user-1";

    private static final TakeRef TAKE = new TakeRef(USER, 42L);

    @Mock
    ActivityRepository activities;

    @Mock
    ParticipationRepository participations;

    @Mock
    ActivityStock stock;

    @Mock
    StockLedger ledger;

    private ActivityParticipation participation;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        participation = new ActivityParticipation(activities, participations, stock, ledger, () -> 42L, clock);
        lenient().when(ledger.claim(anyLong(), any())).thenReturn(true);
    }

    @Test
    void firstParticipationTakesStockAndRecordsTakeNumberOne() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(99));

        Participation result = participation.join(USER, 1L, null);

        assertThat(result).isEqualTo(new Participation.Started(42L, 10L, 99));
        ArgumentCaptor<NewTake> take = ArgumentCaptor.forClass(NewTake.class);
        verify(participations).record(take.capture());
        assertThat(take.getValue().sequence()).isEqualTo(1);
        assertThat(take.getValue().first()).isTrue();
        assertThat(take.getValue().takenAt()).isEqualTo(NOW);
        verify(stock).confirm(1L, TAKE);
        // The hold is written before Redis counts the unit, so a rebuilt counter includes this take; the unit is
        // claimed in the database before the participation is recorded.
        InOrder order = inOrder(participations, stock, ledger);
        order.verify(participations).holdStock(USER, 1L, 42L);
        order.verify(stock).take(activity, TAKE);
        order.verify(ledger).claim(1L, TAKE);
        order.verify(participations).record(any());
        order.verify(ledger).confirm(1L, TAKE);
        verify(participations, never()).dropStockHold(any(), anyLong());
    }

    @Test
    void laterParticipationGetsTheNextNumber() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.of(1));
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(5));

        participation.join(USER, 1L, null);

        ArgumentCaptor<NewTake> take = ArgumentCaptor.forClass(NewTake.class);
        verify(participations).record(take.capture());
        assertThat(take.getValue().sequence()).isEqualTo(3);
    }

    @Test
    void unfinishedParticipationIsResumedWithoutTakingStock() {
        Participation.Resumed unfinished = new Participation.Resumed(7L, 10L);
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.of(unfinished));

        assertThat(participation.join(USER, 1L, null)).isSameAs(unfinished);
        verify(stock, never()).take(any(), any());
    }

    @Test
    void soldOutCounterRefusesTheUser() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.empty());

        assertThatThrownBy(() -> participation.join(USER, 1L, null))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SOLD_OUT));
        verify(participations, never()).record(any());
    }

    @Test
    void holdIsDroppedWhenTheCounterIsSoldOutOrFails() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        IllegalStateException redisDown = new IllegalStateException("Redis down");
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.empty()).thenThrow(redisDown);

        assertThatThrownBy(() -> participation.join(USER, 1L, null)).isInstanceOf(LotteryException.class);
        assertThatThrownBy(() -> participation.join(USER, 1L, null)).isSameAs(redisDown);

        verify(participations, times(2)).dropStockHold(USER, 42L);
        verify(participations, never()).record(any());
    }

    /** Regression: the stock unit used to be lost for good when recording the participation failed. */
    @Test
    void failedRecordingGivesTheStockUnitBack() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(99));
        LotteryException concurrent = new LotteryException(ErrorCode.CONCURRENT_REQUEST, "taken");
        doThrow(concurrent).when(participations).record(any());

        assertThatThrownBy(() -> participation.join(USER, 1L, null)).isSameAs(concurrent);
        verify(stock).giveBack(1L, TAKE);
        verify(ledger).release(1L, TAKE);
        verify(participations).dropStockHold(USER, 42L);
    }

    /** Redis restored an old counter and grants a unit again: the database has no unit left to claim. */
    @Test
    void aUnitTheLedgerRefusesIsSoldOutWhateverRedisSays() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(1));
        when(ledger.claim(1L, TAKE)).thenReturn(false);

        assertThatThrownBy(() -> participation.join(USER, 1L, null))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SOLD_OUT));
        verify(stock).giveBack(1L, TAKE);
        verify(participations).dropStockHold(USER, 42L);
        verify(participations, never()).record(any());
    }

    @Test
    void aFailedClaimGivesTheUnitBackAndLeavesTheClaimToRecovery() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(1));
        IllegalStateException failure = new IllegalStateException("Main database down");
        when(ledger.claim(1L, TAKE)).thenThrow(failure);

        assertThatThrownBy(() -> participation.join(USER, 1L, null)).isSameAs(failure);
        verify(stock).giveBack(1L, TAKE);
        verify(participations).dropStockHold(USER, 42L);
        verify(ledger, never()).release(anyLong(), any());
    }

    @Test
    void aRecordedParticipationStandsEvenIfItsClaimCannotBeConfirmed() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(1));
        doThrow(new IllegalStateException("Main database down")).when(ledger).confirm(1L, TAKE);

        assertThat(participation.join(USER, 1L, null)).isEqualTo(new Participation.Started(42L, 10L, 1));
    }

    @Test
    void repeatKeyReusesCompletedOrUnfinishedParticipationWithoutTakingStock() {
        when(participations.findByRequestKey(USER, "done"))
                .thenReturn(Optional.of(new RecordedTake(7L, 1L, 10L, TakeState.DRAWN)));
        when(participations.findByRequestKey(USER, "pending"))
                .thenReturn(Optional.of(new RecordedTake(8L, 1L, 10L, TakeState.UNFINISHED)));

        assertThat(participation.join(USER, 1L, "done")).isEqualTo(new Participation.Completed(7L, 10L));
        assertThat(participation.join(USER, 1L, "pending")).isEqualTo(new Participation.Resumed(8L, 10L));
        verify(stock, never()).take(any(), any());
    }

    @Test
    void rejectsBlankKeysAndKeysAlreadyUsedByAnotherActivity() {
        when(participations.findByRequestKey(USER, "old"))
                .thenReturn(Optional.of(new RecordedTake(7L, 2L, 10L, TakeState.DRAWN)));

        assertThatThrownBy(() -> participation.join(USER, 1L, " "))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_REQUEST));
        assertThatThrownBy(() -> participation.join(USER, 1L, "old"))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
    }

    @Test
    void newKeyIsStoredEvenIfAnotherDrawIsUnfinished() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(99));

        assertThat(participation.join(USER, 1L, "new")).isInstanceOf(Participation.Started.class);

        ArgumentCaptor<NewTake> take = ArgumentCaptor.forClass(NewTake.class);
        verify(participations).record(take.capture());
        assertThat(take.getValue().requestKey()).isEqualTo("new");
        verify(participations, never()).findUnfinished(USER, 1L);
    }

    @Test
    void concurrentSameKeyReleasesOnlyTheLosingReservationAndReturnsTheWinner() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(99));
        when(participations.findByRequestKey(USER, "same"))
                .thenReturn(Optional.empty(), Optional.of(new RecordedTake(7L, 1L, 10L, TakeState.DRAWN)));
        doThrow(new LotteryException(ErrorCode.CONCURRENT_REQUEST, "racing insert"))
                .when(participations)
                .record(any());

        assertThat(participation.join(USER, 1L, "same")).isEqualTo(new Participation.Completed(7L, 10L));
        verify(stock).giveBack(1L, TAKE);
        verify(stock, never()).confirm(1L, TAKE);
    }

    @Test
    void ambiguousDatabaseFailureLeavesTheUnitForReconciliation() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(stock.take(activity, TAKE)).thenReturn(OptionalInt.of(99));
        IllegalStateException failure = new IllegalStateException("Commit response lost");
        doThrow(failure).when(participations).record(any());

        assertThatThrownBy(() -> participation.join(USER, 1L, null)).isSameAs(failure);
        verify(stock, never()).giveBack(1L, TAKE);
        verify(stock, never()).confirm(1L, TAKE);
    }

    @Test
    void unknownActivityIsNotFound() {
        when(participations.findUnfinished(USER, 9L)).thenReturn(Optional.empty());
        when(activities.find(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> participation.join(USER, 9L, null))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.ACTIVITY_NOT_FOUND));
    }
}
