package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityState;
import java.time.LocalDateTime;

/** Row of {@code activity}. */
public record ActivityRow(
        long activityId,
        String activityName,
        String activityDesc,
        LocalDateTime beginDateTime,
        LocalDateTime endDateTime,
        int stockCount,
        int stockSurplusCount,
        int takeCount,
        long strategyId,
        int state,
        String creator) {

    public static ActivityRow of(Activity activity) {
        return new ActivityRow(
                activity.activityId(),
                activity.name(),
                activity.description(),
                activity.beginTime(),
                activity.endTime(),
                activity.stockCount(),
                activity.stockSurplusCount(),
                activity.takeCount(),
                activity.strategyId(),
                activity.state().code(),
                activity.creator());
    }

    public Activity toActivity() {
        return new Activity(
                activityId,
                activityName,
                activityDesc,
                beginDateTime,
                endDateTime,
                stockCount,
                stockSurplusCount,
                takeCount,
                strategyId,
                ActivityState.fromCode(state),
                creator);
    }
}
