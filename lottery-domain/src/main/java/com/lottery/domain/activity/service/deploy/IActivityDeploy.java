package com.lottery.domain.activity.service.deploy;

import com.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import com.lottery.domain.activity.model.req.ActivityConfigReq;
import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import com.lottery.domain.activity.model.vo.ActivityVO;

import java.util.List;

public interface IActivityDeploy {

    void createActivity(ActivityConfigReq req);

    void updateActivity(ActivityConfigReq req);

    /**
     * <p>
     *
     * @param id ID
     */
    List<ActivityVO> scanToDoActivityList(Long id);

    ActivityInfoLimitPageRich queryActivityInfoLimitPage(ActivityInfoLimitPageReq req);

}
