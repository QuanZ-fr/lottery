package com.lottery.domain.activity;

/** A user's right to one draw in an activity, identified by its take id. */
public sealed interface Participation {

    long takeId();

    long strategyId();

    /** A new participation that took one unit of activity stock. */
    record Started(long takeId, long strategyId, int remainingStock) implements Participation {}

    /** An earlier participation whose draw did not finish, for example after a crash; it is drawn again. */
    record Resumed(long takeId, long strategyId) implements Participation {}

    /** A participation already drawn by an earlier request with the same idempotency key: no new draw. */
    record Completed(long takeId, long strategyId) implements Participation {}
}
