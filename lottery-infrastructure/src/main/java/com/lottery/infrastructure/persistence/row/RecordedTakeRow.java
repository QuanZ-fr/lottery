package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.activity.RecordedTake;
import com.lottery.domain.activity.TakeState;

/** A {@code user_take_activity} row found by its request key. {@code state} is 0 until drawn, then 1. */
public record RecordedTakeRow(long takeId, long activityId, long strategyId, int state) {

    public RecordedTake toRecordedTake() {
        return new RecordedTake(takeId, activityId, strategyId, ParticipationStates.of(state));
    }

    /** Stored participation states. */
    public static final class ParticipationStates {

        private ParticipationStates() {}

        public static TakeState of(int code) {
            return switch (code) {
                case 0 -> TakeState.UNFINISHED;
                case 1 -> TakeState.DRAWN;
                default -> throw new IllegalStateException("Unknown participation state " + code);
            };
        }
    }
}
