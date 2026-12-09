package com.lottery.domain.activity.service.deploy.impl;

import com.lottery.domain.activity.model.aggregates.ActivityConfigRich;
import com.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import com.lottery.domain.activity.model.req.ActivityConfigReq;
import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import com.lottery.domain.activity.model.vo.ActivityVO;
import com.lottery.domain.activity.model.vo.AwardVO;
import com.lottery.domain.activity.model.vo.StrategyDetailVO;
import com.lottery.domain.activity.model.vo.StrategyVO;
import com.lottery.domain.activity.repository.IActivityRepository;
import com.lottery.domain.activity.service.deploy.IActivityDeploy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.List;

@Service
public class ActivityDeployImpl implements IActivityDeploy {

    private Logger logger = LoggerFactory.getLogger(ActivityDeployImpl.class);

    @Resource
    private IActivityRepository activityRepository;

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void createActivity(ActivityConfigReq req) {
        logger.info("Creating activity {}", req.getActivityId());
        ActivityConfigRich activityConfigRich = req.getActivityConfigRich();
        try {
            // Activity
            ActivityVO activity = activityConfigRich.getActivity();
            activityRepository.addActivity(activity);

            // Awards
            List<AwardVO> awardList = activityConfigRich.getAwardList();
            activityRepository.addAward(awardList);

            // Strategy
            StrategyVO strategy = activityConfigRich.getStrategy();
            activityRepository.addStrategy(strategy);

            // Strategy details
            List<StrategyDetailVO> strategyDetailList = activityConfigRich.getStrategy().getStrategyDetailList();
            activityRepository.addStrategyDetailList(strategyDetailList);

            logger.info("Activity {} created", req.getActivityId());
        } catch (DuplicateKeyException e) {
            logger.error("Cannot create activity {}: duplicate key", req.getActivityId(), e);
            throw e;
        }
    }

    @Override
    public void updateActivity(ActivityConfigReq req) {
        // TODO: not needed for the draw flow yet
    }

    @Override
    public List<ActivityVO> scanToDoActivityList(Long id) {
        return activityRepository.scanToDoActivityList(id);
    }

    @Override
    public ActivityInfoLimitPageRich queryActivityInfoLimitPage(ActivityInfoLimitPageReq req) {
        return activityRepository.queryActivityInfoLimitPage(req);
    }

}
