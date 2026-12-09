package com.lottery.infrastructure.persistence;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.NewTake;
import com.lottery.domain.activity.Participation;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.RecordedTake;
import com.lottery.domain.activity.StockUsage;
import com.lottery.domain.activity.TakeState;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.infrastructure.persistence.mapper.ParticipationMapper;
import com.lottery.infrastructure.persistence.row.RecordedTakeRow;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisParticipationRepository implements ParticipationRepository {

    private final ParticipationMapper participations;
    private final ShardTransactions shards;

    public MyBatisParticipationRepository(ParticipationMapper participations, ShardTransactions shards) {
        this.participations = participations;
        this.shards = shards;
    }

    @Override
    public Optional<Participation.Resumed> findUnfinished(String userId, long activityId) {
        return Optional.ofNullable(shards.forUser(userId, status -> participations.findUnfinished(userId, activityId)))
                .map(take -> new Participation.Resumed(take.takeId(), take.strategyId()));
    }

    @Override
    public Optional<RecordedTake> findByRequestKey(String userId, String requestKey) {
        return Optional.ofNullable(
                        shards.forUser(userId, status -> participations.findByRequestKey(userId, requestKey)))
                .map(RecordedTakeRow::toRecordedTake);
    }

    @Override
    public Optional<TakeState> takeState(String userId, long takeId) {
        return Optional.ofNullable(shards.forUser(userId, status -> participations.takeState(userId, takeId)))
                .map(RecordedTakeRow.ParticipationStates::of);
    }

    @Override
    public boolean settleExpiredStock(String userId, long takeId) {
        return shards.forUser(userId, status -> {
            participations.lockStockTake(userId, takeId);
            if (participations.takeState(userId, takeId) != null) {
                participations.deleteStockGuard(userId, takeId);
                return true;
            }
            participations.markStockTakeReleased(userId, takeId);
            return false;
        });
    }

    @Override
    public void holdStock(String userId, long activityId, long takeId) {
        shards.forUser(userId, status -> {
            participations.holdStock(userId, activityId, takeId);
            return null;
        });
    }

    @Override
    public void dropStockHold(String userId, long takeId) {
        shards.forUser(userId, status -> {
            participations.dropStockHold(userId, takeId);
            return null;
        });
    }

    @Override
    public List<TakeRef> staleHolds(long activityId, Duration olderThan) {
        return shards.router()
                .databases()
                .flatMap(database ->
                        shards
                                .in(database, status -> participations.staleHolds(activityId, olderThan.toSeconds()))
                                .stream())
                .map(held -> new TakeRef(held.userId(), held.takeId()))
                .toList();
    }

    @Override
    public StockUsage stockUsage(long activityId) {
        List<StockUsage> perShard = shards.router()
                .databases()
                .map(database -> shards.inSnapshot(
                        database,
                        status -> new StockUsage(
                                participations.countTakes(activityId),
                                participations.heldTakes(activityId).stream()
                                        .map(held -> new TakeRef(held.userId(), held.takeId()))
                                        .toList())))
                .toList();
        return new StockUsage(
                perShard.stream().mapToLong(StockUsage::recorded).sum(),
                perShard.stream().flatMap(usage -> usage.held().stream()).toList());
    }

    @Override
    public long countTakes(long activityId) {
        return shards.router()
                .databases()
                .mapToLong(database -> shards.in(database, status -> participations.countTakes(activityId)))
                .sum();
    }

    @Override
    public OptionalInt participationsLeft(String userId, long activityId) {
        Integer left = shards.forUser(userId, status -> participations.participationsLeft(userId, activityId));
        return left == null ? OptionalInt.empty() : OptionalInt.of(left);
    }

    @Override
    public void record(NewTake take) {
        try {
            shards.forUser(take.userId(), status -> {
                participations.lockStockTake(take.userId(), take.takeId());
                if (participations.stockTakeReleased(take.userId(), take.takeId())) {
                    throw new LotteryException(
                            ErrorCode.CONCURRENT_REQUEST, "Participation stock was already returned");
                }
                if (take.first()) {
                    participations.insertCount(take);
                } else if (participations.decrementLeft(take.userId(), take.activityId()) == 0) {
                    throw concurrentRequest(take);
                }
                // The uuid (user, activity, sequence) is unique: two requests cannot both use participation n.
                participations.insertTake(take, take.userId() + "_" + take.activityId() + "_" + take.sequence());
                participations.deleteStockGuard(take.userId(), take.takeId());
                return null;
            });
        } catch (DuplicateKeyException e) {
            throw concurrentRequest(take);
        }
    }

    @Override
    public boolean markDrawn(String userId, long activityId, long takeId) {
        return shards.forUser(userId, status -> participations.markDrawn(userId, activityId, takeId) == 1);
    }

    private static LotteryException concurrentRequest(NewTake take) {
        return new LotteryException(
                ErrorCode.CONCURRENT_REQUEST, "Another request is taking part in activity " + take.activityId());
    }
}
