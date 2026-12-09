package com.lottery.domain.activity.service.partake.impl;

import com.lottery.domain.support.sharding.ShardRouter;
import com.lottery.common.Constants;
import com.lottery.common.Result;
import com.lottery.domain.activity.model.req.PartakeReq;
import com.lottery.domain.activity.model.res.StockResult;
import com.lottery.domain.activity.model.vo.*;
import com.lottery.domain.activity.repository.IUserTakeActivityRepository;
import com.lottery.domain.activity.service.partake.BaseActivityPartake;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import java.util.Date;
import java.util.List;

@Service
public class ActivityPartakeImpl extends BaseActivityPartake {

    private Logger logger = LoggerFactory.getLogger(ActivityPartakeImpl.class);

    @Resource
    private IUserTakeActivityRepository userTakeActivityRepository;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private ShardRouter dbRouter;

    private TransactionTemplate drawOrderTransaction;

    @PostConstruct
    void configureDrawOrderTransaction() {
        // The reservation transaction uses the default database. Suspend it before opening a shard connection.
        drawOrderTransaction = new TransactionTemplate(transactionTemplate.getTransactionManager());
        drawOrderTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    protected UserTakeActivityVO queryNoConsumedTakeActivityOrder(Long activityId, String uId) {
        return userTakeActivityRepository.queryNoConsumedTakeActivityOrder(activityId, uId);
    }

    @Override
    protected Result checkActivityBill(PartakeReq partake, ActivityBillVO bill) {
        // State
        if (!Constants.ActivityState.DOING.getCode().equals(bill.getState())) {
            logger.warn("Activity is not running, state={}", bill.getState());
            return Result.buildResult(Constants.ResponseCode.UN_ERROR, "Activity is not running");
        }

        // Time window
        if (bill.getBeginDateTime().after(partake.getPartakeDate()) || bill.getEndDateTime().before(partake.getPartakeDate())) {
            logger.warn("Activity is outside its time window, begin={} end={}", bill.getBeginDateTime(), bill.getEndDateTime());
            return Result.buildResult(Constants.ResponseCode.UN_ERROR, "Activity is outside its time window");
        }

        // Stock
        if (bill.getStockSurplusCount() <= 0) {
            logger.warn("Activity out of stock, stockSurplusCount={}", bill.getStockSurplusCount());
            return Result.buildResult(Constants.ResponseCode.UN_ERROR, "Activity is out of stock");
        }

        // Personal limit
        if (null != bill.getUserTakeLeftCount() && bill.getUserTakeLeftCount() <= 0) {
            logger.warn("No participations left for the user, userTakeLeftCount={}", bill.getUserTakeLeftCount());
            return Result.buildResult(Constants.ResponseCode.UN_ERROR, "No participations left for this user");
        }

        return Result.buildSuccessResult();
    }

    @Override
    protected Result subtractionActivityStock(PartakeReq req) {
        int count = activityRepository.subtractionActivityStock(req.getActivityId());
        if (0 == count) {
            logger.error("Cannot decrease activity stock, activityId={}", req.getActivityId());
            return Result.buildResult(Constants.ResponseCode.NO_UPDATE);
        }
        return Result.buildSuccessResult();
    }

    @Override
    protected StockResult subtractionActivityStockByRedis(String uId, Long activityId, Integer stockCount, Date endDateTime) {
        return activityRepository.subtractionActivityStockByRedis(uId, activityId, stockCount, endDateTime);
    }

    @Override
    protected void recoverActivityCacheStockByRedis(Long activityId, String tokenKey, String code) {
        activityRepository.recoverActivityCacheStockByRedis(activityId, tokenKey, code);
    }

    @Override
    protected Result grabActivity(PartakeReq partake, ActivityBillVO bill, Long takeId) {
        try {
            dbRouter.route(partake.getuId());
            return transactionTemplate.execute(status -> {
                try {
                    // Decrease the remaining personal participations
                    int updateCount = userTakeActivityRepository.subtractionLeftCount(bill.getActivityId(), bill.getActivityName(), bill.getTakeCount(), bill.getUserTakeLeftCount(), partake.getuId());
                    if (0 == updateCount) {
                        status.setRollbackOnly();
                        logger.error("Cannot take part: personal participation count not updated, activityId={} uId={}", partake.getActivityId(), partake.getuId());
                        return Result.buildResult(Constants.ResponseCode.NO_UPDATE);
                    }

                    // Insert the participation record
                    userTakeActivityRepository.takeActivity(bill.getActivityId(), bill.getActivityName(), bill.getStrategyId(), bill.getTakeCount(), bill.getUserTakeLeftCount(), partake.getuId(), partake.getPartakeDate(), takeId);
                } catch (DuplicateKeyException e) {
                    status.setRollbackOnly();
                    logger.error("Cannot take part: duplicate key, activityId={} uId={}", partake.getActivityId(), partake.getuId(), e);
                    return Result.buildResult(Constants.ResponseCode.INDEX_DUP);
                }
                return Result.buildSuccessResult();
            });
        } finally {
            dbRouter.clear();
        }
    }

    @Override
    public Result recordDrawOrder(DrawOrderVO drawOrder) {
        try {
            dbRouter.route(drawOrder.getuId());
            return drawOrderTransaction.execute(status -> {
                try {
                    // Mark the participation as consumed
                    int lockCount = userTakeActivityRepository.lockTackActivity(drawOrder.getuId(), drawOrder.getActivityId(), drawOrder.getTakeId());
                    if (0 == lockCount) {
                        status.setRollbackOnly();
                        logger.error("Cannot record winning order: participation already consumed, activityId={} uId={}", drawOrder.getActivityId(), drawOrder.getuId());
                        return Result.buildResult(Constants.ResponseCode.NO_UPDATE);
                    }

                    // Save the winning order
                    userTakeActivityRepository.saveUserStrategyExport(drawOrder);
                } catch (DuplicateKeyException e) {
                    status.setRollbackOnly();
                    logger.error("Cannot record winning order: duplicate key, activityId={} uId={}", drawOrder.getActivityId(), drawOrder.getuId(), e);
                    return Result.buildResult(Constants.ResponseCode.INDEX_DUP);
                }
                return Result.buildSuccessResult();
            });
        } finally {
            dbRouter.clear();
        }

    }

    @Override
    public boolean hasRecordedDraw(String uId, Long takeId) {
        try {
            dbRouter.route(uId);
            return Boolean.TRUE.equals(drawOrderTransaction.execute(status ->
                    userTakeActivityRepository.hasRecordedDraw(uId, takeId)));
        } finally {
            dbRouter.clear();
        }
    }

    @Override
    public Result lockTackActivity(String uId, Long activityId, Long takeId) {
        try {
            dbRouter.route(uId);
            return drawOrderTransaction.execute(status -> {
                try {
                    // Mark the participation as consumed
                    int lockCount = userTakeActivityRepository.lockTackActivity(uId, activityId, takeId);
                    if (0 == lockCount) {
                        status.setRollbackOnly();
                        logger.error("Cannot record losing draw: participation already consumed, activityId={} uId={}", activityId, uId);
                        return Result.buildResult(Constants.ResponseCode.NO_UPDATE);
                    }
                } catch (DuplicateKeyException e) {
                    status.setRollbackOnly();
                    logger.error("Cannot record losing draw: duplicate key, activityId={} uId={}", activityId, uId, e);
                    return Result.buildResult(Constants.ResponseCode.INDEX_DUP);
                }
                return Result.buildSuccessResult();
            });
        } finally {
            dbRouter.clear();
        }
    }

    @Override
    public void updateInvoiceMqState(String uId, Long orderId, Integer mqState) {
        userTakeActivityRepository.updateInvoiceMqState(uId, orderId, mqState);
    }

    @Override
    public List<InvoiceVO> scanInvoiceMqState(int dbCount, int tbCount) {
        try {
            dbRouter.routeTo(dbCount, tbCount);

            return userTakeActivityRepository.scanInvoiceMqState();
        } finally {
            dbRouter.clear();
        }
    }

    @Override
    public void updateActivityStock(ActivityPartakeRecordVO activityPartakeRecordVO) {
        userTakeActivityRepository.updateActivityStock(activityPartakeRecordVO);
    }

}
