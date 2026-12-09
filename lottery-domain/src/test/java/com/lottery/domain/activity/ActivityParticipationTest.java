package com.lottery.domain.activity;

import static com.lottery.domain.activity.Activities.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ActivityParticipationTest {

    private static final String USER = "user-1";

    @Mock
    ActivityRepository activities;

    @Mock
    ParticipationRepository participations;

    @Mock
    ActivityStock stock;

    private ActivityParticipation participation;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        participation = new ActivityParticipation(activities, participations, stock, () -> 42L, clock);
    }

    @Test
    void firstParticipationTakesStockAndRecordsTakeNumberOne() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity)).thenReturn(OptionalInt.of(99));

        Participation result = participation.join(USER, 1L);

        assertThat(result).isEqualTo(new Participation.Started(42L, 10L, 99));
        ArgumentCaptor<NewTake> take = ArgumentCaptor.forClass(NewTake.class);
        verify(participations).record(take.capture());
        assertThat(take.getValue().sequence()).isEqualTo(1);
        assertThat(take.getValue().first()).isTrue();
        assertThat(take.getValue().takenAt()).isEqualTo(NOW);
    }

    @Test
    void laterParticipationGetsTheNextNumber() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.of(1));
        when(stock.take(activity)).thenReturn(OptionalInt.of(5));

        participation.join(USER, 1L);

        ArgumentCaptor<NewTake> take = ArgumentCaptor.forClass(NewTake.class);
        verify(participations).record(take.capture());
        assertThat(take.getValue().sequence()).isEqualTo(3);
    }

    @Test
    void unfinishedParticipationIsResumedWithoutTakingStock() {
        Participation.Resumed unfinished = new Participation.Resumed(7L, 10L);
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.of(unfinished));

        assertThat(participation.join(USER, 1L)).isSameAs(unfinished);
        verify(stock, never()).take(any());
    }

    @Test
    void soldOutCounterRefusesTheUser() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity)).thenReturn(OptionalInt.empty());

        assertThatThrownBy(() -> participation.join(USER, 1L))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SOLD_OUT));
        verify(participations, never()).record(any());
    }

    /** Regression: the stock unit used to be lost for good when recording the participation failed. */
    @Test
    void failedRecordingGivesTheStockUnitBack() {
        Activity activity = Activities.running();
        when(activities.find(1L)).thenReturn(Optional.of(activity));
        when(participations.findUnfinished(USER, 1L)).thenReturn(Optional.empty());
        when(participations.participationsLeft(USER, 1L)).thenReturn(OptionalInt.empty());
        when(stock.take(activity)).thenReturn(OptionalInt.of(99));
        LotteryException concurrent = new LotteryException(ErrorCode.CONCURRENT_REQUEST, "taken");
        doThrow(concurrent).when(participations).record(any());

        assertThatThrownBy(() -> participation.join(USER, 1L)).isSameAs(concurrent);
        verify(stock).giveBack(1L);
    }

    @Test
    void unknownActivityIsNotFound() {
        when(participations.findUnfinished(USER, 9L)).thenReturn(Optional.empty());
        when(activities.find(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> participation.join(USER, 9L))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.ACTIVITY_NOT_FOUND));
    }
}
