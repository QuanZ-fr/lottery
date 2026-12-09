package com.lottery.domain.activity;

import com.lottery.domain.shared.Page;
import java.util.List;
import java.util.Optional;

/** Activities in the main database. */
public interface ActivityRepository {

    Optional<Activity> find(long activityId);

    /**
     * Saves the activity, its awards and its strategy in one transaction.
     *
     * @throws com.lottery.domain.shared.LotteryException with {@code DUPLICATE_ACTIVITY} when an id is taken
     */
    void create(NewActivity activity);

    /** Moves the activity from {@code from} to {@code to}; returns {@code false} if its state was not {@code from}. */
    boolean changeState(long activityId, ActivityState from, ActivityState to);

    /** Approved and running activities with an id above {@code afterActivityId}, in id order. */
    List<Activity> findScheduled(long afterActivityId, int limit);

    Page<Activity> search(ActivitySearch search);

    /** Lowers the displayed remaining stock to {@code surplus}; never raises it, so late events are harmless. */
    void lowerStockSurplus(long activityId, int surplus);

    /** Sets the displayed remaining stock to the value reconciled from the recorded participations. */
    void storeStockSurplus(long activityId, int surplus);
}
