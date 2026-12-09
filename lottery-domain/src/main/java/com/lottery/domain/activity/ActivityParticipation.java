package com.lottery.domain.activity;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.IdGenerator;
import com.lottery.domain.shared.LotteryException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.OptionalInt;

/** Lets a user take part in an activity, which gives one draw. */
public final class ActivityParticipation {

    private final ActivityRepository activities;
    private final ParticipationRepository participations;
    private final ActivityStock stock;
    private final IdGenerator ids;
    private final Clock clock;

    public ActivityParticipation(
            ActivityRepository activities,
            ParticipationRepository participations,
            ActivityStock stock,
            IdGenerator ids,
            Clock clock) {
        this.activities = activities;
        this.participations = participations;
        this.stock = stock;
        this.ids = ids;
        this.clock = clock;
    }

    /**
     * Resumes the user's unfinished participation if there is one, otherwise takes a new one.
     *
     * @throws LotteryException when the activity does not accept the user now
     */
    public Participation join(String userId, long activityId) {
        Optional<Participation.Resumed> unfinished = participations.findUnfinished(userId, activityId);
        if (unfinished.isPresent()) {
            return unfinished.get();
        }

        Activity activity = activities
                .find(activityId)
                .orElseThrow(() -> new LotteryException(ErrorCode.ACTIVITY_NOT_FOUND, "No activity " + activityId));
        OptionalInt left = participations.participationsLeft(userId, activityId);
        LocalDateTime now = LocalDateTime.now(clock);
        activity.checkOpenForDraw(now, left.orElse(activity.takeCount()));

        int remainingStock = stock.take(activity)
                .orElseThrow(() -> new LotteryException(ErrorCode.SOLD_OUT, "Activity " + activityId + " is sold out"));
        long takeId = ids.nextId();
        int sequence = left.isPresent() ? activity.takeCount() - left.getAsInt() + 1 : 1;
        try {
            participations.record(new NewTake(
                    takeId,
                    userId,
                    activityId,
                    activity.name(),
                    activity.strategyId(),
                    sequence,
                    activity.takeCount(),
                    now));
        } catch (RuntimeException failure) {
            // The unit was taken in Redis but no participation uses it: give it back, or it is lost for good.
            stock.giveBack(activityId);
            throw failure;
        }
        return new Participation.Started(takeId, activity.strategyId(), remainingStock);
    }
}
