package com.lottery.application.process.draw.impl;

import com.lottery.application.mq.producer.InvoicePublisher;
import com.lottery.application.mq.producer.KafkaProducer;
import com.lottery.application.process.draw.IActivityDrawProcess;
import com.lottery.application.process.draw.req.DrawProcessReq;
import com.lottery.application.process.draw.res.DrawProcessResult;
import com.lottery.application.process.draw.res.RuleQuantificationCrowdResult;
import com.lottery.common.Constants;
import com.lottery.common.Result;
import com.lottery.domain.activity.model.req.PartakeReq;
import com.lottery.domain.activity.model.res.PartakeResult;
import com.lottery.domain.activity.model.vo.ActivityPartakeRecordVO;
import com.lottery.domain.activity.model.vo.DrawOrderVO;
import com.lottery.domain.activity.model.vo.InvoiceVO;
import com.lottery.domain.activity.service.partake.IActivityPartake;
import com.lottery.domain.rule.model.req.DecisionMatterReq;
import com.lottery.domain.rule.model.res.EngineResult;
import com.lottery.domain.rule.service.engine.EngineFilter;
import com.lottery.domain.strategy.model.req.DrawReq;
import com.lottery.domain.strategy.model.res.DrawResult;
import com.lottery.domain.strategy.model.vo.DrawAwardVO;
import com.lottery.domain.strategy.model.vo.DrawReservation;
import com.lottery.domain.strategy.repository.IDrawReservationRepository;
import com.lottery.domain.strategy.repository.IDrawReservationRepository.Outcome;
import com.lottery.domain.strategy.service.draw.IDrawExec;
import com.lottery.domain.support.ids.IIdGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Map;

@Service
public class ActivityDrawProcessImpl implements IActivityDrawProcess {

    private Logger logger = LoggerFactory.getLogger(ActivityDrawProcessImpl.class);

    @Resource
    private IActivityPartake activityPartake;

    @Resource
    private IDrawExec drawExec;

    @Resource(name = "ruleEngineHandle")
    private EngineFilter engineFilter;

    @Resource
    private Map<Constants.Ids, IIdGenerator> idGeneratorMap;

    @Resource
    private KafkaProducer kafkaProducer;

    @Resource
    private IDrawReservationRepository reservations;

    @Resource
    private InvoicePublisher invoicePublisher;

    @Override
    public DrawProcessResult doDrawProcess(DrawProcessReq req) {
        // 1. Take part in the activity
        PartakeResult partakeResult = activityPartake.doPartake(new PartakeReq(req.getuId(), req.getActivityId()));
        if (!Constants.ResponseCode.SUCCESS.getCode().equals(partakeResult.getCode()) && !Constants.ResponseCode.NOT_CONSUMED_TAKE.getCode().equals(partakeResult.getCode())) {
            return new DrawProcessResult(partakeResult.getCode(), partakeResult.getInfo());
        }

        // 2. First successful participation: publish it to sync the stored stock
        if (Constants.ResponseCode.SUCCESS.getCode().equals(partakeResult.getCode())) {
            ActivityPartakeRecordVO activityPartakeRecord = new ActivityPartakeRecordVO();
            activityPartakeRecord.setuId(req.getuId());
            activityPartakeRecord.setActivityId(req.getActivityId());
            activityPartakeRecord.setStockCount(partakeResult.getStockCount());
            activityPartakeRecord.setStockSurplusCount(partakeResult.getStockSurplusCount());
            // Publish the participation so the stored stock is synced asynchronously
            kafkaProducer.sendLotteryActivityPartakeRecord(activityPartakeRecord);
        }

        Long strategyId = partakeResult.getStrategyId();
        Long takeId = partakeResult.getTakeId();

        DrawReq drawReq = new DrawReq(req.getuId(), strategyId);
        DrawReservation reservation = reservations.reserve(takeId, req.getuId(), strategyId,
                () -> drawExec.selectAward(drawReq));
        DrawResult drawResult = drawExec.resultForAward(drawReq, reservation.getAwardId());

        if (Constants.DrawState.FAIL.getCode().equals(drawResult.getDrawState())) {
            Outcome outcome = reservations.settle(reservation.getId(), ignored -> {
                Result result = activityPartake.lockTackActivity(req.getuId(), req.getActivityId(), takeId);
                return wasSuccessful(result) ? Outcome.RECORDED : Outcome.RELEASED;
            });
            return outcome == Outcome.RELEASED
                    ? new DrawProcessResult(Constants.ResponseCode.UN_ERROR.getCode(), Constants.ResponseCode.UN_ERROR.getInfo())
                    : new DrawProcessResult(Constants.ResponseCode.LOSING_DRAW.getCode(), Constants.ResponseCode.LOSING_DRAW.getInfo());
        }

        DrawAwardVO award = drawResult.getDrawAwardInfo();
        DrawOrderVO order = buildDrawOrderVO(req, strategyId, takeId, award);
        Outcome outcome = reservations.settle(reservation.getId(), ignored -> {
            if (wasSuccessful(activityPartake.recordDrawOrder(order))) {
                return Outcome.RECORDED;
            }
            // The shard might have committed during an earlier attempt before the reservation was confirmed.
            return activityPartake.hasRecordedDraw(req.getuId(), takeId) ? Outcome.CONFIRMED : Outcome.RELEASED;
        });
        if (outcome == Outcome.RELEASED) {
            return new DrawProcessResult(Constants.ResponseCode.NO_UPDATE.getCode(), Constants.ResponseCode.NO_UPDATE.getInfo());
        }

        if (outcome == Outcome.RECORDED) {
            invoicePublisher.publish(buildInvoiceVO(order));
        }
        return new DrawProcessResult(Constants.ResponseCode.SUCCESS.getCode(), Constants.ResponseCode.SUCCESS.getInfo(), award);
    }

    private boolean wasSuccessful(Result result) {
        return Constants.ResponseCode.SUCCESS.getCode().equals(result.getCode());
    }

    @Override
    public RuleQuantificationCrowdResult doRuleQuantificationCrowd(DecisionMatterReq req) {
        // 1. Run the rule tree
        EngineResult engineResult = engineFilter.process(req);

        if (!engineResult.isSuccess()) {
            return new RuleQuantificationCrowdResult(Constants.ResponseCode.RULE_ERR.getCode(), Constants.ResponseCode.RULE_ERR.getInfo());
        }

        // 2. Build the result
        RuleQuantificationCrowdResult ruleQuantificationCrowdResult = new RuleQuantificationCrowdResult(Constants.ResponseCode.SUCCESS.getCode(), Constants.ResponseCode.SUCCESS.getInfo());
        ruleQuantificationCrowdResult.setActivityId(Long.valueOf(engineResult.getNodeValue()));

        return ruleQuantificationCrowdResult;
    }

    private DrawOrderVO buildDrawOrderVO(DrawProcessReq req, Long strategyId, Long takeId, DrawAwardVO drawAwardVO) {
        long orderId = idGeneratorMap.get(Constants.Ids.SnowFlake).nextId();
        DrawOrderVO drawOrderVO = new DrawOrderVO();
        drawOrderVO.setuId(req.getuId());
        drawOrderVO.setTakeId(takeId);
        drawOrderVO.setActivityId(req.getActivityId());
        drawOrderVO.setOrderId(orderId);
        drawOrderVO.setStrategyId(strategyId);
        drawOrderVO.setStrategyMode(drawAwardVO.getStrategyMode());
        drawOrderVO.setGrantType(drawAwardVO.getGrantType());
        drawOrderVO.setGrantDate(drawAwardVO.getGrantDate());
        drawOrderVO.setGrantState(Constants.GrantState.INIT.getCode());
        drawOrderVO.setAwardId(drawAwardVO.getAwardId());
        drawOrderVO.setAwardType(drawAwardVO.getAwardType());
        drawOrderVO.setAwardName(drawAwardVO.getAwardName());
        drawOrderVO.setAwardContent(drawAwardVO.getAwardContent());
        return drawOrderVO;
    }

    private InvoiceVO buildInvoiceVO(DrawOrderVO drawOrderVO) {
        InvoiceVO invoiceVO = new InvoiceVO();
        invoiceVO.setuId(drawOrderVO.getuId());
        invoiceVO.setOrderId(drawOrderVO.getOrderId());
        invoiceVO.setAwardId(drawOrderVO.getAwardId());
        invoiceVO.setAwardType(drawOrderVO.getAwardType());
        invoiceVO.setAwardName(drawOrderVO.getAwardName());
        invoiceVO.setAwardContent(drawOrderVO.getAwardContent());
        invoiceVO.setShippingAddress(null);
        invoiceVO.setExtInfo(null);
        return invoiceVO;
    }

}
