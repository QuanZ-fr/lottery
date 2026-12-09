package com.lottery.application.jobs;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityAction;
import com.lottery.domain.activity.ActivityLifecycle;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.shared.LotteryException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Starts approved activities when their period begins and closes them when it ends. ShedLock runs the job on
 * one instance at a time.
 */
@Component
public class ActivityStateJob {

    private static final Logger log = LoggerFactory.getLogger(ActivityStateJob.class);
    private static final int PAGE_SIZE = 100;

    private final ActivityRepository activities;
    private final ActivityLifecycle lifecycle;
    private final Clock clock;

    public ActivityStateJob(ActivityRepository activities, ActivityLifecycle lifecycle, Clock clock) {
        this.activities = activities;
        this.lifecycle = lifecycle;
        this.clock = clock;
    }

    @Scheduled(cron = "${lottery.jobs.activity-state-cron:0 * * * * *}")
    @SchedulerLock(name = "activityState", lockAtMostFor = "PT5M")
    public void advanceActivities() {
        LocalDateTime now = LocalDateTime.now(clock);
        int changed = 0;
        List<Activity> page = activities.findScheduled(0, PAGE_SIZE);
        while (!page.isEmpty()) {
            for (Activity activity : page) {
                changed += activity.scheduledAction(now)
                        .map(action -> apply(activity, action))
                        .orElse(0);
            }
            page = activities.findScheduled(page.getLast().activityId(), PAGE_SIZE);
        }
        if (changed > 0) {
            log.info("{} activities started or closed", changed);
        }
    }

    private int apply(Activity activity, ActivityAction action) {
        try {
            lifecycle.apply(activity.activityId(), action);
            return 1;
        } catch (LotteryException e) {
            // Changed by an operator meanwhile; the next run sees the new state.
            log.info("Activity {} not changed: {}", activity.activityId(), e.getMessage());
            return 0;
        }
    }
}
