package com.lottery.domain.activity;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** Participations, stored in the user's shard. */
public interface ParticipationRepository {

    /** The user's participation in the activity that was taken but not drawn yet, if any. */
    Optional<Participation.Resumed> findUnfinished(String userId, long activityId);

    /** The participation taken by the user's request with this idempotency key, in any activity. */
    Optional<RecordedTake> findByRequestKey(String userId, String requestKey);

    /** State of the participation, or empty if it was never recorded. */
    Optional<TakeState> takeState(String userId, long takeId);

    /**
     * Records that this take is about to use a unit of the activity's stock, before the stock counter counts it.
     * If the counter is lost, its rebuild counts the held takes as well as the recorded ones.
     */
    void holdStock(String userId, long activityId, long takeId);

    /** Removes the hold of a take that got no stock unit. A hold that recovery already released is kept. */
    void dropStockHold(String userId, long takeId);

    /**
     * Holds of the activity older than {@code olderThan}, from every shard, that recovery has not released: the
     * request stopped, possibly before Redis counted its unit.
     */
    List<TakeRef> staleHolds(long activityId, Duration olderThan);

    /**
     * Recorded participations and unrecorded holds of the activity, across the shards. Each shard is read from
     * one snapshot, so a take that records its participation meanwhile is counted once.
     */
    StockUsage stockUsage(long activityId);

    /** Returns true if recorded. Otherwise permanently closes this take before its stock can be returned. */
    boolean settleExpiredStock(String userId, long takeId);

    /** Participations the user has left in the activity, or empty if the user never took part. */
    OptionalInt participationsLeft(String userId, long activityId);

    /** Participations recorded in the activity, over all shards: what its stock really used. */
    long countTakes(long activityId);

    /**
     * Records the participation and lowers the user's remaining count in one transaction.
     *
     * @throws com.lottery.domain.shared.LotteryException with {@code CONCURRENT_REQUEST} when another request of
     *     the same user got there first
     */
    void record(NewTake take);

    /** Marks a participation as drawn; returns {@code false} if it was already drawn. */
    boolean markDrawn(String userId, long activityId, long takeId);
}
