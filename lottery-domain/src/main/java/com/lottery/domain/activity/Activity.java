package com.lottery.domain.activity;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * A prize draw campaign. Times are UTC.
 *
 * @param stockCount number of participations the activity allows in total
 * @param stockSurplusCount participations left as last reconciled, for display: the live counter in Redis decides
 *     whether the activity is sold out
 * @param takeCount number of participations allowed per user
 */
public record Activity(
        long activityId,
        String name,
        String description,
        LocalDateTime beginTime,
        LocalDateTime endTime,
        int stockCount,
        int stockSurplusCount,
        int takeCount,
        long strategyId,
        ActivityState state,
        String creator) {

    /** A new activity in {@link ActivityState#EDITING} with its whole stock available. */
    public static Activity draft(
            long activityId,
            String name,
            String description,
            LocalDateTime beginTime,
            LocalDateTime endTime,
            int stock,
            int participationsPerUser,
            long strategyId,
            String creator) {
        return new Activity(
                activityId,
                name,
                description,
                beginTime,
                endTime,
                stock,
                stock,
                participationsPerUser,
                strategyId,
                ActivityState.EDITING,
                creator);
    }

    /**
     * Checks that a user with {@code participationsLeft} remaining participations may draw at {@code now}.
     *
     * @throws LotteryException when the activity is not running, outside its period or the user has no
     *     participation left. Whether stock is left is decided by {@link ActivityStock#take}.
     */
    public void checkOpenForDraw(LocalDateTime now, int participationsLeft) {
        if (state != ActivityState.RUNNING) {
            throw new LotteryException(ErrorCode.ACTIVITY_NOT_RUNNING, "Activity " + activityId + " is not running");
        }
        if (now.isBefore(beginTime) || now.isAfter(endTime)) {
            throw new LotteryException(
                    ErrorCode.OUTSIDE_ACTIVITY_PERIOD, "Activity " + activityId + " is outside its period");
        }
        if (participationsLeft <= 0) {
            throw new LotteryException(
                    ErrorCode.NO_PARTICIPATION_LEFT, "No participation left in activity " + activityId);
        }
    }

    /** The action the scheduler should apply at {@code now}: start an approved activity, close an ended one. */
    public Optional<ActivityAction> scheduledAction(LocalDateTime now) {
        if (state == ActivityState.APPROVED && !now.isBefore(beginTime) && !now.isAfter(endTime)) {
            return Optional.of(ActivityAction.START);
        }
        if ((state == ActivityState.RUNNING || state == ActivityState.APPROVED) && now.isAfter(endTime)) {
            return Optional.of(ActivityAction.CLOSE);
        }
        return Optional.empty();
    }
}
