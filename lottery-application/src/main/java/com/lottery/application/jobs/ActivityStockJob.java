package com.lottery.application.jobs;

import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.ActivityStockReconciliation;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reconciles the stock of running activities with the participations actually recorded: settles units left in
 * flight by a crash and refreshes the remaining stock shown in the back office.
 */
@Component
public class ActivityStockJob {

    private static final Logger log = LoggerFactory.getLogger(ActivityStockJob.class);
    private static final int PAGE_SIZE = 100;

    private final ActivityRepository activities;
    private final ActivityStockReconciliation reconciliation;
    private final LotteryMetrics metrics;

    public ActivityStockJob(
            ActivityRepository activities, ActivityStockReconciliation reconciliation, LotteryMetrics metrics) {
        this.activities = activities;
        this.reconciliation = reconciliation;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${lottery.stock.reconcile-delay:PT1M}")
    @SchedulerLock(name = "activityStock", lockAtMostFor = "PT10M")
    public void reconcileRunningActivities() {
        List<Activity> page = activities.findScheduled(0, PAGE_SIZE);
        while (!page.isEmpty()) {
            page.stream()
                    .filter(activity -> activity.state() == ActivityState.RUNNING)
                    .forEach(this::reconcile);
            page = activities.findScheduled(page.getLast().activityId(), PAGE_SIZE);
        }
    }

    private void reconcile(Activity activity) {
        try {
            ActivityStockReconciliation.Result result = reconciliation.reconcile(activity);
            metrics.stockUnitsSettled(result.confirmed(), result.givenBack());
            if (result.givenBack() > 0) {
                log.warn(
                        "Activity {}: {} stock units left by a stopped request were given back",
                        activity.activityId(),
                        result.givenBack());
            }
            if (result.holdsReleased() > 0) {
                log.warn(
                        "Activity {}: {} stock holds left by a stopped request were released",
                        activity.activityId(),
                        result.holdsReleased());
            }
            if (result.claimsReleased() > 0) {
                log.warn(
                        "Activity {}: {} stock claims of takes never recorded were released",
                        activity.activityId(),
                        result.claimsReleased());
            }
            if (result.counterDiscarded()) {
                metrics.stockCounterDiscarded();
                log.error(
                        "Activity {}: the stock counter was {} the recorded participations (Redis failover,"
                                + " restore or lost keys?); dropped, the next draw rebuilds it",
                        activity.activityId(),
                        result.counter() == ActivityStockReconciliation.CounterCheck.BEHIND ? "behind" : "ahead of");
            }
        } catch (RuntimeException failure) {
            log.error("Cannot reconcile the stock of activity {}", activity.activityId(), failure);
        }
    }
}
