package com.lottery.domain.activity.service.partake;

import com.lottery.domain.activity.model.req.PartakeReq;
import com.lottery.domain.activity.model.vo.ActivityBillVO;
import com.lottery.domain.activity.repository.IActivityRepository;

import jakarta.annotation.Resource;

/**
 * 活动领取模操作，一些通用的数据服务
 */
public class ActivityPartakeSupport {

    @Resource
    protected IActivityRepository activityRepository;

    protected ActivityBillVO queryActivityBill(PartakeReq req){
        return activityRepository.queryActivityBill(req);
    }

}
