package com.lottery.domain.activity;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;

/** Applies life cycle actions, such as approval, to stored activities. */
public final class ActivityLifecycle {

    private final ActivityRepository activities;

    public ActivityLifecycle(ActivityRepository activities) {
        this.activities = activities;
    }

    /**
     * @return the new state
     * @throws LotteryException when the activity does not exist, its state refuses the action, or another
     *     request changed it at the same time
     */
    public ActivityState apply(long activityId, ActivityAction action) {
        Activity activity = activities
                .find(activityId)
                .orElseThrow(() -> new LotteryException(ErrorCode.ACTIVITY_NOT_FOUND, "No activity " + activityId));
        ActivityState next = activity.state().after(action);
        // Compare-and-set on the state column: of two concurrent changes, only one succeeds.
        if (!activities.changeState(activityId, activity.state(), next)) {
            throw new LotteryException(ErrorCode.CONCURRENT_REQUEST, "Activity " + activityId + " changed meanwhile");
        }
        return next;
    }
}
