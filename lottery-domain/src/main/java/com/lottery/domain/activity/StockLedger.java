package com.lottery.domain.activity;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import java.time.Duration;
import java.util.List;

/**
 * The durable cap on an activity's stock. Redis decides fast who gets a unit, but a counter it restores from an
 * old state (failover to a lagging replica, backup) could grant units again; every unit Redis grants must also
 * be claimed here, and there are never more claims than units.
 *
 * <p>A claim is released only once the take is known never to record its participation: refused by its own
 * request, or marked released in the user's database by recovery.
 */
public interface StockLedger {

    /**
     * Claims a unit of the activity for the take. Claiming a take that has its claim already returns true.
     *
     * @return false when every unit of the activity is claimed
     */
    boolean claim(long activityId, TakeRef take);

    /** The take's participation was recorded: its claim is used for good. Best effort; recovery catches up. */
    void confirm(long activityId, TakeRef take);

    /** Frees the take's unit. Does nothing if the take has no claim. */
    void release(long activityId, TakeRef take);

    /** Claims older than {@code olderThan} whose participation is not known to be recorded. */
    List<TakeRef> unconfirmed(long activityId, Duration olderThan);
}
