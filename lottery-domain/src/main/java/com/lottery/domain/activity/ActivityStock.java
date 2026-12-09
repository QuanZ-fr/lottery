package com.lottery.domain.activity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Live participation counter of each activity, shared by all instances. It alone decides whether an activity is
 * sold out.
 *
 * <p>A unit taken for a participation stays <em>in flight</em> until the participation is recorded
 * ({@link #confirm}) or its recording fails ({@link #giveBack}). Units left in flight by a process that stopped
 * in between are found with {@link #inFlightSince} and settled by {@link ActivityStockReconciliation}.
 */
public interface ActivityStock {

    /**
     * Takes one unit for the participation {@code take}; returns the number of units left, or empty when the
     * activity is sold out.
     */
    OptionalInt take(Activity activity, TakeRef take);

    /** The participation was recorded: its unit is used for good. Best effort; reconciliation catches up. */
    void confirm(long activityId, TakeRef take);

    /** The participation was not recorded: its unit is available again. Does nothing if it is not in flight. */
    void giveBack(long activityId, TakeRef take);

    /** Units still in flight that were taken before {@code before}. */
    List<TakeRef> inFlightSince(long activityId, Instant before);

    /** The activity's counter, read at one instant, or empty if there is none. */
    Optional<Counter> counter(long activityId);

    /** Drops the activity's counter, found stale; the next take rebuilds it from the user databases. */
    void discardCounter(long activityId);

    /**
     * @param used units counted as used
     * @param inFlight units among them whose participation is neither confirmed nor given back yet
     */
    record Counter(long used, long inFlight) {}

    /** Identifies a participation: its user (who decides the shard) and its take id. */
    record TakeRef(String userId, long takeId) {}
}
