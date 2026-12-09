package com.lottery.domain.activity.repository;

import com.lottery.common.Constants;
import com.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import com.lottery.domain.activity.model.req.PartakeReq;
import com.lottery.domain.activity.model.res.StockResult;
import com.lottery.domain.activity.model.vo.*;

import java.util.Date;
import java.util.List;

public interface IActivityRepository {

    void addActivity(ActivityVO activity);

    void addAward(List<AwardVO> awardList);

    void addStrategy(StrategyVO strategy);

    void addStrategyDetailList(List<StrategyDetailVO> strategyDetailList);

    boolean alterStatus(Long activityId, Enum<Constants.ActivityState> beforeState, Enum<Constants.ActivityState> afterState);

    ActivityBillVO queryActivityBill(PartakeReq req);

    int subtractionActivityStock(Long activityId);

    /**
     * @param id ID
     */
    List<ActivityVO> scanToDoActivityList(Long id);

    StockResult subtractionActivityStockByRedis(String uId, Long activityId, Integer stockCount, Date endDateTime);

    void recoverActivityCacheStockByRedis(Long activityId, String tokenKey, String code);

    ActivityInfoLimitPageRich queryActivityInfoLimitPage(ActivityInfoLimitPageReq req);

}
