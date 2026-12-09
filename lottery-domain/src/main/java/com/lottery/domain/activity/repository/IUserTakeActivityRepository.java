package com.lottery.domain.activity.repository;

import com.lottery.domain.activity.model.vo.ActivityPartakeRecordVO;
import com.lottery.domain.activity.model.vo.DrawOrderVO;
import com.lottery.domain.activity.model.vo.InvoiceVO;
import com.lottery.domain.activity.model.vo.UserTakeActivityVO;

import java.util.Date;
import java.util.List;

public interface IUserTakeActivityRepository {

    int subtractionLeftCount(Long activityId, String activityName, Integer takeCount, Integer userTakeLeftCount, String uId);

    void takeActivity(Long activityId, String activityName, Long strategyId, Integer takeCount, Integer userTakeLeftCount, String uId, Date takeDate, Long takeId);

    int lockTackActivity(String uId, Long activityId, Long takeId);

    void saveUserStrategyExport(DrawOrderVO drawOrder);

    boolean hasRecordedDraw(String uId, Long takeId);

    UserTakeActivityVO queryNoConsumedTakeActivityOrder(Long activityId, String uId);

    void updateInvoiceMqState(String uId, Long orderId, Integer mqState);

    List<InvoiceVO> scanInvoiceMqState();

    void updateActivityStock(ActivityPartakeRecordVO activityPartakeRecordVO);

}
