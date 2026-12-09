package com.lottery.domain.activity;

import java.time.LocalDateTime;

/**
 * A participation to record in the user's shard.
 *
 * @param sequence 1 for the user's first participation in the activity, then 2, 3...
 * @param allowed participations allowed per user in the activity
 * @param requestKey idempotency key of the request, or {@code null}
 */
public record NewTake(
        long takeId,
        String userId,
        long activityId,
        String activityName,
        long strategyId,
        int sequence,
        int allowed,
        LocalDateTime takenAt,
        String requestKey) {

    public boolean first() {
        return sequence == 1;
    }
}
