package com.lottery.application.draw;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.messaging.ParticipationEvent;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.activity.ActivityParticipation;
import com.lottery.domain.activity.Participation;
import com.lottery.domain.activity.ParticipationRepository;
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
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * The draw use case: take part, reserve the result in the main database, record it in the user's shard,
 * then publish the prize for delivery. See {@code docs/reliability.md} for the failure cases.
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
            LotteryMetrics metrics) {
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
    }

    /**
     * @throws LotteryException when the activity refuses the user or a concurrent request of the same user won
     */
    public DrawOutcome draw(String userId, long activityId) {
        return metrics.recordDraw(() -> drawOnce(userId, activityId));
    }

    /** Draws in the activity the rule tree picks for the user's profile (for example age and gender). */
    public DrawOutcome drawForProfile(String userId, long treeId, Map<String, String> facts) {
        long activityId = rules.decide(treeId, facts)
                .map(Long::parseLong)
                .orElseThrow(
                        () -> new LotteryException(ErrorCode.NO_MATCHING_ACTIVITY, "No activity matches this profile"));
        return draw(userId, activityId);
    }

    private DrawOutcome drawOnce(String userId, long activityId) {
        Participation taken = participation.join(userId, activityId);
        if (taken instanceof Participation.Started started) {
            events.participationTaken(new ParticipationEvent(activityId, userId, started.remainingStock()));
        }
        long strategyId = taken.strategyId();
        DrawReservation reservation =
                reservations.reserve(taken.takeId(), userId, strategyId, () -> prizeDraw.selectAward(strategyId));
        return reservation.won()
                ? settleWin(userId, activityId, taken, reservation)
                : settleLoss(userId, activityId, taken, reservation);
    }

    private DrawOutcome settleLoss(String userId, long activityId, Participation taken, DrawReservation reservation) {
        Outcome outcome = reservations.settle(
                reservation.id(),
                locked -> participations.markDrawn(userId, activityId, taken.takeId())
                        ? Outcome.RECORDED
                        : Outcome.RELEASED);
        if (outcome == Outcome.RELEASED) {
            throw alreadyDrawn(taken);
        }
        return new DrawOutcome.Lost(activityId);
    }

    private DrawOutcome settleWin(String userId, long activityId, Participation taken, DrawReservation reservation) {
        Award award = strategies
                .findAward(reservation.awardId())
                .orElseThrow(
                        () -> new LotteryException(ErrorCode.AWARD_NOT_FOUND, "No award " + reservation.awardId()));
        WinningOrder order = new WinningOrder(
                ids.nextId(), userId, activityId, taken.takeId(), prizeDraw.strategy(taken.strategyId()), award);
        Outcome outcome = reservations.settle(reservation.id(), locked -> {
            if (orders.recordWin(order)) {
                return Outcome.RECORDED;
            }
            // An earlier attempt may have written the shard and then failed before confirming the reservation.
            return orders.hasRecordedDraw(userId, taken.takeId()) ? Outcome.CONFIRMED : Outcome.RELEASED;
        });
        if (outcome == Outcome.RELEASED) {
            throw alreadyDrawn(taken);
        }
        if (outcome == Outcome.RECORDED) {
            events.publishInvoice(order.invoice());
        }
        return new DrawOutcome.Won(activityId, award);
    }

    private static LotteryException alreadyDrawn(Participation taken) {
        return new LotteryException(
                ErrorCode.CONCURRENT_REQUEST, "Participation " + taken.takeId() + " was drawn by another request");
    }
}
