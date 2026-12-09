package com.lottery.application.activity;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityAction;
import com.lottery.domain.activity.ActivityLifecycle;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.activity.ActivitySearch;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.NewActivity;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.shared.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Activity management for the back office: create, review and search activities. */
@Service
public class ActivityAdminService {

    private static final Logger log = LoggerFactory.getLogger(ActivityAdminService.class);

    private final ActivityRepository activities;
    private final ActivityLifecycle lifecycle;

    public ActivityAdminService(ActivityRepository activities, ActivityLifecycle lifecycle) {
        this.activities = activities;
        this.lifecycle = lifecycle;
    }

    public Activity create(NewActivity activity) {
        activities.create(activity);
        log.info(
                "Activity {} created by {}",
                activity.activity().activityId(),
                activity.activity().creator());
        return activity.activity();
    }

    public Activity find(long activityId) {
        return activities
                .find(activityId)
                .orElseThrow(() -> new LotteryException(ErrorCode.ACTIVITY_NOT_FOUND, "No activity " + activityId));
    }

    public ActivityState apply(long activityId, ActivityAction action, String operator) {
        ActivityState state = lifecycle.apply(activityId, action);
        log.info("Activity {}: {} by {}, now {}", activityId, action, operator, state);
        return state;
    }

    public Page<Activity> search(ActivitySearch search) {
        return activities.search(search);
    }
}
