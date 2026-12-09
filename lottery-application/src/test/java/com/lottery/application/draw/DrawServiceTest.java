package com.lottery.application.draw;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.messaging.ParticipationEvent;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.activity.ActivityParticipation;
import com.lottery.domain.activity.Participation;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.RecordedTake;
import com.lottery.domain.activity.TakeState;
import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.rule.RuleEngine;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.strategy.DrawReservation;
import com.lottery.domain.strategy.DrawReservationRepository;
import com.lottery.domain.strategy.DrawReservationRepository.Outcome;
import com.lottery.domain.strategy.GrantType;
import com.lottery.domain.strategy.PrizeDraw;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyMode;
import com.lottery.domain.strategy.StrategyRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DrawServiceTest {

    private static final String USER = "alice";
    private static final long ACTIVITY = 100L;
    private static final long STRATEGY = 10L;
    private static final long TAKE = 7L;
    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final Award COUPON = new Award("coupon", AwardType.COUPON, "Coupon", "5 EUR");

    @Mock
    ActivityParticipation participation;

    @Mock
    ParticipationRepository participations;

    @Mock
    PrizeDraw prizeDraw;

    @Mock
    StrategyRepository strategies;

    @Mock
    DrawReservationRepository reservations;

    @Mock
    OrderRepository orders;

    @Mock
    RuleEngine rules;

    @Mock
    LotteryEventPublisher events;

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private DrawService service;

    @BeforeEach
    void setUp() {
        service = new DrawService(
                participation,
                participations,
                prizeDraw,
                strategies,
                reservations,
                orders,
                rules,
                () -> 900L,
                events,
                new LotteryMetrics(meters),
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(prizeDraw.strategy(STRATEGY))
                .thenReturn(new Strategy(STRATEGY, "", StrategyMode.SINGLE, GrantType.IMMEDIATE, null, List.of()));
        when(strategies.findAward("coupon")).thenReturn(Optional.of(COUPON));
    }

    @Test
    void winningDrawRecordsTheOrderAndPublishesItsInvoice() {
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Started(TAKE, STRATEGY, 41));
        reserve("coupon");
        when(orders.recordWin(any())).thenReturn(true);

        DrawOutcome outcome = service.draw(USER, ACTIVITY, null);

        assertThat(outcome).isEqualTo(new DrawOutcome.Won(ACTIVITY, COUPON));
        verify(events).participationTaken(new ParticipationEvent(ACTIVITY, USER, 41));
        verify(events).publishInvoice(new Invoice(900L, USER, "coupon", AwardType.COUPON, "Coupon", "5 EUR"));
        assertThat(meters.counter("lottery.draws", "outcome", "won", "reason", "none")
                        .count())
                .isEqualTo(1);
    }

    @Test
    void prizesOfScheduledAndManualGrantsAreRecordedButNotSentBeforeTheyAreDue() {
        LocalDateTime now = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        when(prizeDraw.strategy(STRATEGY))
                .thenReturn(strategy(GrantType.SCHEDULED, now.plusDays(1)))
                .thenReturn(strategy(GrantType.MANUAL, null))
                .thenReturn(strategy(GrantType.SCHEDULED, now));
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        reserve("coupon");
        when(orders.recordWin(any())).thenReturn(true);

        assertThat(service.draw(USER, ACTIVITY, null)).isEqualTo(new DrawOutcome.Won(ACTIVITY, COUPON));
        assertThat(service.draw(USER, ACTIVITY, null)).isEqualTo(new DrawOutcome.Won(ACTIVITY, COUPON));
        verify(orders, times(2)).recordWin(any());
        verify(events, never()).publishInvoice(any());

        // Due now: sent at once like an immediate grant.
        service.draw(USER, ACTIVITY, null);
        verify(events).publishInvoice(any());
    }

    private static Strategy strategy(GrantType grantType, LocalDateTime grantDate) {
        return new Strategy(STRATEGY, "", StrategyMode.SINGLE, grantType, grantDate, List.of());
    }

    @Test
    void losingDrawMarksTheParticipationDrawn() {
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        reserve(null);
        when(participations.markDrawn(USER, ACTIVITY, TAKE)).thenReturn(true);

        assertThat(service.draw(USER, ACTIVITY, null)).isEqualTo(new DrawOutcome.Lost(ACTIVITY));
        verify(events, never()).participationTaken(any());
        verifyNoInteractions(orders);
    }

    @Test
    void shardRefusingTheOrderReleasesTheReservationAndPublishesNothing() {
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        reserve("coupon");
        when(orders.recordWin(any())).thenReturn(false);
        when(orders.hasRecordedDraw(USER, TAKE)).thenReturn(false);

        assertThatThrownBy(() -> service.draw(USER, ACTIVITY, null))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONCURRENT_REQUEST));
        verify(events, never()).publishInvoice(any());
        assertThat(meters.counter("lottery.draws", "outcome", "rejected", "reason", "CONCURRENT_REQUEST")
                        .count())
                .isEqualTo(1);
    }

    @Test
    void orderWrittenByAnEarlierAttemptIsNotPublishedTwice() {
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        reserve("coupon");
        when(orders.recordWin(any())).thenReturn(false);
        when(orders.hasRecordedDraw(USER, TAKE)).thenReturn(true);

        assertThat(service.draw(USER, ACTIVITY, null)).isInstanceOf(DrawOutcome.Won.class);
        verify(events, never()).publishInvoice(any());
    }

    @Test
    void profileDrawUsesTheActivityChosenByTheRuleTree() {
        when(rules.decide(5L, Map.of("age", "30"))).thenReturn(Optional.of("100"));
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        reserve(null);
        when(participations.markDrawn(USER, ACTIVITY, TAKE)).thenReturn(true);

        assertThat(service.drawForProfile(USER, 5L, Map.of("age", "30"), null))
                .isEqualTo(new DrawOutcome.Lost(ACTIVITY));
    }

    @Test
    void profileWithoutMatchingActivityIsRefused() {
        when(rules.decide(anyLong(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.drawForProfile(USER, 5L, Map.of(), null))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NO_MATCHING_ACTIVITY));
    }

    @Test
    void expiredReservationRetriesOnceAndRecordsOnlyTheReplacement() {
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        DrawReservation first = new DrawReservation(1L, TAKE, USER, STRATEGY, "coupon", DrawReservation.State.PENDING);
        DrawReservation replacement =
                new DrawReservation(2L, TAKE, USER, STRATEGY, null, DrawReservation.State.PENDING);
        when(reservations.reserve(eq(TAKE), eq(USER), eq(STRATEGY), any())).thenReturn(first, replacement);
        when(reservations.settle(eq(1L), any())).thenReturn(Outcome.EXPIRED);
        when(reservations.settle(eq(2L), any())).thenReturn(Outcome.RECORDED);
        when(participations.takeState(USER, TAKE)).thenReturn(Optional.of(TakeState.UNFINISHED));

        assertThat(service.draw(USER, ACTIVITY, null)).isEqualTo(new DrawOutcome.Lost(ACTIVITY));
        verify(reservations).settle(eq(2L), any());
        verifyNoInteractions(orders, events);
    }

    @Test
    void releasedReservationReturnsThePrizeAlreadyRecordedByAnotherRequest() {
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(TAKE, STRATEGY));
        reserve("coupon");
        when(participations.takeState(USER, TAKE)).thenReturn(Optional.of(TakeState.DRAWN));
        when(orders.findPrize(USER, TAKE)).thenReturn(Optional.of(COUPON));

        assertThat(service.draw(USER, ACTIVITY, null)).isEqualTo(new DrawOutcome.Won(ACTIVITY, COUPON));
        verifyNoInteractions(events);
    }

    @Test
    void profileRetryKeepsItsFirstActivityWithoutRunningTheRecommendationAgain() {
        when(participations.findByRequestKey(USER, "profile-draw"))
                .thenReturn(Optional.of(new RecordedTake(TAKE, ACTIVITY, STRATEGY, TakeState.DRAWN)));
        when(participation.join(USER, ACTIVITY, "profile-draw"))
                .thenReturn(new Participation.Completed(TAKE, STRATEGY));

        assertThat(service.drawForProfile(USER, 5L, Map.of(), "profile-draw"))
                .isEqualTo(new DrawOutcome.Lost(ACTIVITY));
        verifyNoInteractions(rules, reservations, events);
    }

    @SuppressWarnings("unchecked")
    private void reserve(String awardId) {
        DrawReservation reservation =
                new DrawReservation(1L, TAKE, USER, STRATEGY, awardId, DrawReservation.State.PENDING);
        when(reservations.reserve(eq(TAKE), eq(USER), eq(STRATEGY), any())).thenAnswer(call -> {
            ((Function<Set<String>, Optional<String>>) call.getArgument(3)).apply(Set.of());
            return reservation;
        });
        when(reservations.settle(eq(1L), any()))
                .thenAnswer(call -> ((Function<DrawReservation, Outcome>) call.getArgument(1)).apply(reservation));
    }
}
