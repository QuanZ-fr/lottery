package com.lottery.application.process.deploy;

import com.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;

public interface IActivityDeployProcess {

    ActivityInfoLimitPageRich queryActivityInfoLimitPage(ActivityInfoLimitPageReq req);

}
