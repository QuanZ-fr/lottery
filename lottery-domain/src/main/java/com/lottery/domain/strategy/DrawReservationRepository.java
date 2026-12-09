package com.lottery.domain.strategy;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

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
        /** No order exists; the stock was given back and the reservation deleted. */
        RELEASED
    }

    /**
     * Returns the reservation of the take, creating it if needed. On creation {@code selectAward} runs and the
     * chosen award's stock is taken, all in one transaction, so a take never takes stock twice.
     */
    DrawReservation reserve(long takeId, String userId, long strategyId, Supplier<Optional<String>> selectAward);

    /**
     * Locks the reservation and calls {@code recordResult} to write the user's shard. {@link Outcome#RELEASED}
     * gives the stock back; the other outcomes confirm the reservation.
     */
    Outcome settle(long reservationId, Function<DrawReservation, Outcome> recordResult);

    /** Pending reservations older than five minutes, left by a crash between the two writes. */
    List<Long> expiredReservationIds();

    /** Like {@link #settle} but only for a reservation that is still expired once locked. */
    Outcome releaseIfExpired(long reservationId, Function<DrawReservation, Outcome> checkResult);
}
