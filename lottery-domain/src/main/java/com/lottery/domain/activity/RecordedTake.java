package com.lottery.domain.activity;

/** A participation found by the idempotency key of the request that took it. */
public record RecordedTake(long takeId, long activityId, long strategyId, TakeState state) {}
