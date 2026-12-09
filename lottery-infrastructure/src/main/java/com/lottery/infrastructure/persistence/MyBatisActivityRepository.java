package com.lottery.infrastructure.persistence;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityRepository;
import com.lottery.domain.activity.ActivitySearch;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.NewActivity;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.shared.Page;
import com.lottery.domain.strategy.Strategy;
import com.lottery.infrastructure.persistence.mapper.ActivityMapper;
import com.lottery.infrastructure.persistence.mapper.StrategyMapper;
import com.lottery.infrastructure.persistence.row.ActivityRow;
import com.lottery.infrastructure.persistence.row.AwardRow;
import com.lottery.infrastructure.persistence.row.StrategyAwardRow;
import com.lottery.infrastructure.persistence.row.StrategyRow;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MyBatisActivityRepository implements ActivityRepository {

    private static final Logger log = LoggerFactory.getLogger(MyBatisActivityRepository.class);

    private final ActivityMapper activities;
    private final StrategyMapper strategies;

    public MyBatisActivityRepository(ActivityMapper activities, StrategyMapper strategies) {
        this.activities = activities;
        this.strategies = strategies;
    }

    @Override
    public Optional<Activity> find(long activityId) {
        return Optional.ofNullable(activities.findById(activityId)).map(ActivityRow::toActivity);
    }

    @Override
    @Transactional
    public void create(NewActivity activity) {
        Strategy strategy = activity.strategy();
        try {
            strategies.insertAwards(activity.awards().stream().map(AwardRow::of).toList());
            strategies.insertStrategy(new StrategyRow(
                    strategy.strategyId(),
                    strategy.description(),
                    strategy.mode().code(),
                    strategy.grantType().code(),
                    strategy.grantDate()));
            strategies.insertStrategyAwards(
                    strategy.strategyId(),
                    strategy.awards().stream().map(StrategyAwardRow::of).toList());
            activities.insert(ActivityRow.of(activity.activity()));
        } catch (DuplicateKeyException e) {
            // The database message names tables and indexes: log it, do not send it to the client.
            log.info(
                    "Duplicate id when creating activity {}: {}",
                    activity.activity().activityId(),
                    e.getMessage());
            throw new LotteryException(
                    ErrorCode.DUPLICATE_ACTIVITY, "The activity, strategy or one of the award ids already exists");
        }
    }

    @Override
    public boolean changeState(long activityId, ActivityState from, ActivityState to) {
        return activities.changeState(activityId, from.code(), to.code()) == 1;
    }

    @Override
    public List<Activity> findScheduled(long afterActivityId, int limit) {
        return activities.findScheduled(afterActivityId, limit).stream()
                .map(ActivityRow::toActivity)
                .toList();
    }

    @Override
    public Page<Activity> search(ActivitySearch search) {
        long total = activities.count(search.activityId(), search.name(), search.creator());
        List<Activity> items = total == 0
                ? List.of()
                : activities
                        .search(search.activityId(), search.name(), search.creator(), search.offset(), search.size())
                        .stream()
                        .map(ActivityRow::toActivity)
                        .toList();
        return new Page<>(total, items);
    }

    @Override
    public void lowerStockSurplus(long activityId, int surplus) {
        activities.lowerStockSurplus(activityId, surplus);
    }

    @Override
    public void storeStockSurplus(long activityId, int surplus) {
        activities.storeStockSurplus(activityId, surplus);
    }
}
