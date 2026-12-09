package com.lottery.application.worker;

import com.lottery.common.Constants;
import com.lottery.common.Result;
import com.lottery.domain.activity.model.vo.ActivityVO;
import com.lottery.domain.activity.service.deploy.IActivityDeploy;
import com.lottery.domain.activity.service.stateflow.IStateHandler;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/**
 * Opens approved activities and closes expired ones.
 * <p>
 * ShedLock keeps the job on one instance at a time when several instances are deployed.
 */
@Component
public class ActivityStateJob {

    private static final Logger logger = LoggerFactory.getLogger(ActivityStateJob.class);

    private final IActivityDeploy activityDeploy;
    private final IStateHandler stateHandler;

    public ActivityStateJob(IActivityDeploy activityDeploy, IStateHandler stateHandler) {
        this.activityDeploy = activityDeploy;
        this.stateHandler = stateHandler;
    }

    @Scheduled(cron = "${lottery.jobs.activity-state-cron:0 * * * * *}")
    @SchedulerLock(name = "activityState", lockAtMostFor = "PT5M")
    public void updateActivityStates() {
        int opened = 0;
        int closed = 0;
        List<ActivityVO> page = activityDeploy.scanToDoActivityList(0L);
        while (!page.isEmpty()) {
            for (ActivityVO activity : page) {
                if (Constants.ActivityState.PASS.getCode().equals(activity.getState())) {
                    opened += succeeded(stateHandler.doing(activity.getActivityId(), Constants.ActivityState.PASS));
                } else if (Constants.ActivityState.DOING.getCode().equals(activity.getState())
                        && activity.getEndDateTime().before(new Date())) {
                    closed += succeeded(stateHandler.close(activity.getActivityId(), Constants.ActivityState.DOING));
                }
            }
            page = activityDeploy.scanToDoActivityList(page.get(page.size() - 1).getId());
        }
        logger.info("Activity state scan finished: {} opened, {} closed", opened, closed);
    }

    private static int succeeded(Result result) {
        return Constants.ResponseCode.SUCCESS.getCode().equals(result.getCode()) ? 1 : 0;
    }
}
