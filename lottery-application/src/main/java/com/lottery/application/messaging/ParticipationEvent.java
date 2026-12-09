package com.lottery.application.messaging;

/** A user took part in an activity; {@code remainingStock} is the Redis counter right after. */
public record ParticipationEvent(long activityId, String userId, int remainingStock) {}
