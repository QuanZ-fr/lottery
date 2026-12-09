package com.lottery.domain.activity.service.stateflow;

import com.lottery.common.Constants;
import com.lottery.common.Result;

public interface IStateHandler {

    Result arraignment(Long activityId, Enum<Constants.ActivityState> currentStatus);

    Result checkPass(Long activityId, Enum<Constants.ActivityState> currentStatus);

    Result checkRefuse(Long activityId, Enum<Constants.ActivityState> currentStatus);

    Result checkRevoke(Long activityId, Enum<Constants.ActivityState> currentStatus);

    Result close(Long activityId, Enum<Constants.ActivityState> currentStatus);

    Result open(Long activityId, Enum<Constants.ActivityState> currentStatus);

    Result doing(Long activityId, Enum<Constants.ActivityState> currentStatus);
    
}
