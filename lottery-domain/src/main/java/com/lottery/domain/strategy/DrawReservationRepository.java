package com.lottery.domain.strategy;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Keeps award stock and draw results consistent across the main database and the user shards without a
 * distributed transaction: the decision is reserved first, then settled once the shard write is known.
 */
public interface DrawReservationRepository {

    /** Result of settling a reservation. */
    enum Outcome {
        /** The order was recorded now; the reservation is confirmed. */
        RECORDED,
        /** The order had been recorded earlier; the reservation is confirmed. */
        CONFIRMED,
        /** The shard refused the order; the stock was given back and the reservation deleted. */
        RELEASED,
        /**
         * The reservation no longer exists: it expired and the recovery job released it, or another request for
         * the same participation released it. The participation may still be undrawn.
         */
        EXPIRED
    }

    /**
     * Returns the reservation of the take, creating it if needed. On creation {@code selectAward} runs and the
     * chosen award's stock is taken, all in one transaction, so a take never takes stock twice. If another draw
     * took the last unit of the chosen award meanwhile, {@code selectAward} runs again with the awards that ran
     * out this way, until it picks an award with stock or nothing.
     */
    DrawReservation reserve(
            long takeId, String userId, long strategyId, Function<Set<String>, Optional<String>> selectAward);

    /**
     * Locks the reservation and calls {@code recordResult} to write the user's shard. {@link Outcome#RELEASED}
     * gives the stock back; the other outcomes confirm the reservation.
     */
    Outcome settle(long reservationId, Function<DrawReservation, Outcome> recordResult);

    /**
     * Pending reservations older than five minutes, left by a crash between the two writes, with an id above
     * {@code afterId}, in id order.
     */
    List<Long> expiredReservationIds(long afterId, int limit);

    /** Like {@link #settle} but only for a reservation that is still expired once locked. */
    Outcome releaseIfExpired(long reservationId, Function<DrawReservation, Outcome> checkResult);
}
