package com.lottery.domain.strategy;

/**
 * The draw decision of one participation, saved in the main database together with the award stock it took.
 *
 * @param awardId the award won, or {@code null} when the draw won nothing
 */
public record DrawReservation(long id, long takeId, String userId, long strategyId, String awardId, State state) {

    public enum State {
        /** Created, no decision yet. */
        PREPARING,
        /** Decision saved and stock taken; the order is not recorded in the user's shard yet. */
        PENDING,
        /** The user's shard holds the result. */
        CONFIRMED
    }

    public boolean won() {
        return awardId != null;
    }
}
