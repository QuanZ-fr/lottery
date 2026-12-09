package com.lottery.domain.activity.service.stateflow;

import com.lottery.common.Constants;
import com.lottery.common.Result;
import com.lottery.domain.activity.repository.IActivityRepository;

import jakarta.annotation.Resource;

public abstract class AbstractState {

    @Resource
    protected IActivityRepository activityRepository;

    public abstract Result arraignment(Long activityId, Enum<Constants.ActivityState> currentState);

    public abstract Result checkPass(Long activityId, Enum<Constants.ActivityState> currentState);

    public abstract Result checkRefuse(Long activityId, Enum<Constants.ActivityState> currentState);

    public abstract Result checkRevoke(Long activityId, Enum<Constants.ActivityState> currentState);

    public abstract Result close(Long activityId, Enum<Constants.ActivityState> currentState);

    public abstract Result open(Long activityId, Enum<Constants.ActivityState> currentState);

    public abstract Result doing(Long activityId, Enum<Constants.ActivityState> currentState);

}
