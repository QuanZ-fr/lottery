package com.lottery.application.draw;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.messaging.ParticipationEvent;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.activity.ActivityParticipation;
import com.lottery.domain.activity.Participation;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.TakeState;
import com.lottery.domain.award.Award;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.award.WinningOrder;
import com.lottery.domain.rule.RuleEngine;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.IdGenerator;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.strategy.DrawReservation;
import com.lottery.domain.strategy.DrawReservationRepository;
import com.lottery.domain.strategy.DrawReservationRepository.Outcome;
import com.lottery.domain.strategy.PrizeDraw;
import com.lottery.domain.strategy.StrategyRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * The draw use case: take part, reserve the result in the main database, record it in the user's shard,
 * then publish the prize for delivery. See {@code docs/reliability.md} for the failure cases.
 *
 * <p>A participation is drawn once. A request that finds it already drawn, by itself or a concurrent request,
 * answers with that earlier result instead of an error.
 */
@Service
public class DrawService {

    private final ActivityParticipation participation;
    private final ParticipationRepository participations;
    private final PrizeDraw prizeDraw;
    private final StrategyRepository strategies;
    private final DrawReservationRepository reservations;
    private final OrderRepository orders;
    private final RuleEngine rules;
    private final IdGenerator ids;
    private final LotteryEventPublisher events;
    private final LotteryMetrics metrics;
    private final Clock clock;

    public DrawService(
            ActivityParticipation participation,
            ParticipationRepository participations,
            PrizeDraw prizeDraw,
            StrategyRepository strategies,
            DrawReservationRepository reservations,
            OrderRepository orders,
            RuleEngine rules,
            IdGenerator ids,
            LotteryEventPublisher events,
            LotteryMetrics metrics,
            Clock clock) {
        this.participation = participation;
        this.participations = participations;
        this.prizeDraw = prizeDraw;
        this.strategies = strategies;
        this.reservations = reservations;
        this.orders = orders;
        this.rules = rules;
        this.ids = ids;
        this.events = events;
        this.metrics = metrics;
        this.clock = clock;
    }

    /**
     * @param requestKey the client's idempotency key, or {@code null}: a retry with the same key gets the result
     *     of the first request instead of a new draw
     * @throws LotteryException when the activity refuses the user
     */
    public DrawOutcome draw(String userId, long activityId, String requestKey) {
        return metrics.recordDraw(() -> drawOnce(userId, activityId, requestKey));
    }

    /**
     * Draws in the activity the rule tree picks for the user's profile (for example age and gender). The profile
     * comes from the client, so it only <em>chooses</em> an activity; who may take part is decided by the
     * activity itself, as for a direct draw.
     */
    public DrawOutcome drawForProfile(String userId, long treeId, Map<String, String> facts, String requestKey) {
        if (requestKey != null) {
            var earlier = participations.findByRequestKey(userId, requestKey);
            if (earlier.isPresent()) {
                return draw(userId, earlier.get().activityId(), requestKey);
            }
        }
        long activityId = rules.decide(treeId, facts)
                .map(Long::parseLong)
                .orElseThrow(
                        () -> new LotteryException(ErrorCode.NO_MATCHING_ACTIVITY, "No activity matches this profile"));
        return draw(userId, activityId, requestKey);
    }

    private DrawOutcome drawOnce(String userId, long activityId, String requestKey) {
        Participation taken = participation.join(userId, activityId, requestKey);
        return switch (taken) {
            case Participation.Completed completed -> earlierResult(userId, activityId, completed.takeId());
            case Participation.Started started -> {
                events.participationTaken(new ParticipationEvent(activityId, userId, started.remainingStock()));
                yield drawTake(userId, activityId, taken, true);
            }
            case Participation.Resumed resumed -> drawTake(userId, activityId, resumed, true);
        };
    }

    private DrawOutcome drawTake(String userId, long activityId, Participation taken, boolean mayRetry) {
        long strategyId = taken.strategyId();
        DrawReservation reservation = reservations.reserve(
                taken.takeId(), userId, strategyId, soldOut -> prizeDraw.selectAward(strategyId, soldOut));
        Optional<WinningOrder> order = reservation.won()
                ? Optional.of(winningOrder(userId, activityId, taken, reservation))
                : Optional.empty();
        Outcome outcome = reservations.settle(reservation.id(), locked -> order.map(this::recordWin)
                .orElseGet(() -> participations.markDrawn(userId, activityId, taken.takeId())
                        ? Outcome.RECORDED
                        : Outcome.RELEASED));
        return switch (outcome) {
            case RECORDED -> {
                // Scheduled grants are published by InvoiceRetryJob once due; manual ones when an operator releases
                // them.
                order.filter(win -> win.strategy().grantsAt(LocalDateTime.now(clock)))
                        .ifPresent(win -> events.publishInvoice(win.invoice()));
                yield order.<DrawOutcome>map(win -> new DrawOutcome.Won(activityId, win.award()))
                        .orElseGet(() -> new DrawOutcome.Lost(activityId));
            }
            case CONFIRMED ->
                order.<DrawOutcome>map(win -> new DrawOutcome.Won(activityId, win.award()))
                        .orElseGet(() -> new DrawOutcome.Lost(activityId));
            case RELEASED, EXPIRED -> unsettled(userId, activityId, taken, mayRetry);
        };
    }

    private Outcome recordWin(WinningOrder order) {
        if (orders.recordWin(order)) {
            return Outcome.RECORDED;
        }
        // An earlier attempt may have written the shard and then failed before confirming the reservation.
        return orders.hasRecordedDraw(order.userId(), order.takeId()) ? Outcome.CONFIRMED : Outcome.RELEASED;
    }

    /**
     * This request's reservation did not settle: either the participation was drawn meanwhile (answer with that
     * result) or its reservation expired before the draw finished (draw it again, once).
     */
    private DrawOutcome unsettled(String userId, long activityId, Participation taken, boolean mayRetry) {
        Optional<TakeState> state = participations.takeState(userId, taken.takeId());
        if (state.equals(Optional.of(TakeState.DRAWN))) {
            return earlierResult(userId, activityId, taken.takeId());
        }
        if (state.equals(Optional.of(TakeState.UNFINISHED)) && mayRetry) {
            return drawTake(userId, activityId, taken, false);
        }
        throw new LotteryException(
                ErrorCode.CONCURRENT_REQUEST, "The draw of participation " + taken.takeId() + " did not finish; retry");
    }

    private DrawOutcome earlierResult(String userId, long activityId, long takeId) {
        return orders.findPrize(userId, takeId)
                .<DrawOutcome>map(award -> new DrawOutcome.Won(activityId, award))
                .orElseGet(() -> new DrawOutcome.Lost(activityId));
    }

    private WinningOrder winningOrder(
            String userId, long activityId, Participation taken, DrawReservation reservation) {
        Award award = strategies
                .findAward(reservation.awardId())
                .orElseThrow(
                        () -> new LotteryException(ErrorCode.AWARD_NOT_FOUND, "No award " + reservation.awardId()));
        return new WinningOrder(
                ids.nextId(), userId, activityId, taken.takeId(), prizeDraw.strategy(taken.strategyId()), award);
    }
}
