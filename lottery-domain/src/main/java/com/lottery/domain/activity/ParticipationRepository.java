package com.lottery.domain.activity;

import java.util.Optional;
import java.util.OptionalInt;

/** Participations, stored in the user's shard. */
public interface ParticipationRepository {

    /** The user's participation in the activity that was taken but not drawn yet, if any. */
    Optional<Participation.Resumed> findUnfinished(String userId, long activityId);

    /** Participations the user has left in the activity, or empty if the user never took part. */
    OptionalInt participationsLeft(String userId, long activityId);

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
