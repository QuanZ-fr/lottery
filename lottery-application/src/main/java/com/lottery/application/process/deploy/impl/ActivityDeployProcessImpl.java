package com.lottery.application.process.deploy.impl;

import com.lottery.application.process.deploy.IActivityDeployProcess;
import com.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import com.lottery.domain.activity.service.deploy.IActivityDeploy;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

/**
 * 活动部署实现
 */
@Service
public class ActivityDeployProcessImpl implements IActivityDeployProcess {

    @Resource
    private IActivityDeploy activityDeploy;

    @Override
    public ActivityInfoLimitPageRich queryActivityInfoLimitPage(ActivityInfoLimitPageReq req) {
        return activityDeploy.queryActivityInfoLimitPage(req);
    }
}
