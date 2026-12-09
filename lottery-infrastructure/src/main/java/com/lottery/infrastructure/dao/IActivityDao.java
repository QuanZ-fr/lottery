package com.lottery.infrastructure.dao;

import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import com.lottery.domain.activity.model.req.PartakeReq;
import com.lottery.domain.activity.model.vo.AlterStateVO;
import com.lottery.infrastructure.po.Activity;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;
import java.util.Map;

@Mapper
public interface IActivityDao {

    void insert(Activity req);

    Activity queryActivityById(Long activityId);

    /**
     * @param alterStateVO [activityId、beforeState、afterState]
     */
    int alterState(AlterStateVO alterStateVO);

    int subtractionActivityStock(Long activityId);

    /**
     * @param id ID
     */
    List<Activity> scanToDoActivityList(Long id);

    void updateActivityStock(Activity activity);

    Long queryActivityInfoCount(ActivityInfoLimitPageReq req);

    List<Activity> queryActivityInfoList(ActivityInfoLimitPageReq req);

}
