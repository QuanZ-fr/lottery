package com.lottery.infrastructure.persistence;

import com.lottery.domain.strategy.DrawReservation;
import com.lottery.domain.strategy.DrawReservationRepository;
import com.lottery.infrastructure.persistence.mapper.DrawReservationMapper;
import com.lottery.infrastructure.persistence.mapper.StrategyMapper;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

/** Reservations live in the main database, next to the award stock they take. */
@Repository
public class MyBatisDrawReservationRepository implements DrawReservationRepository {

    private final DrawReservationMapper reservations;
    private final StrategyMapper strategies;
    private final TransactionTemplate transaction;

    public MyBatisDrawReservationRepository(
            DrawReservationMapper reservations, StrategyMapper strategies, TransactionTemplate transaction) {
        this.reservations = reservations;
        this.strategies = strategies;
        this.transaction = transaction;
    }

    @Override
    public DrawReservation reserve(
            long takeId, String userId, long strategyId, Supplier<Optional<String>> selectAward) {
        return transaction.execute(status -> {
            // Insert-if-absent then lock: concurrent requests for one take queue on the same row.
            reservations.create(takeId, userId, strategyId);
            DrawReservation reservation = reservations.lockByTakeId(takeId);
            if (!userId.equals(reservation.userId()) || strategyId != reservation.strategyId()) {
                throw new IllegalStateException("Reservation does not match take " + takeId);
            }
            if (reservation.state() != DrawReservation.State.PREPARING) {
                return reservation;
            }
            String awardId = selectAward
                    .get()
                    .filter(award -> strategies.deductStock(strategyId, award) == 1)
                    .orElse(null);
            reservations.saveDecision(reservation.id(), awardId);
            return new DrawReservation(
                    reservation.id(), takeId, userId, strategyId, awardId, DrawReservation.State.PENDING);
        });
    }

    @Override
    public Outcome settle(long reservationId, Function<DrawReservation, Outcome> recordResult) {
        return transaction.execute(status -> resolve(reservations.lockById(reservationId), recordResult));
    }

    @Override
    public List<Long> expiredReservationIds(long afterId, int limit) {
        return reservations.expiredIds(afterId, limit);
    }

    @Override
    public Outcome releaseIfExpired(long reservationId, Function<DrawReservation, Outcome> checkResult) {
        return transaction.execute(status -> resolve(reservations.lockExpiredById(reservationId), checkResult));
    }

    private Outcome resolve(DrawReservation reservation, Function<DrawReservation, Outcome> recordResult) {
        if (reservation == null) {
            return Outcome.EXPIRED;
        }
        if (reservation.state() == DrawReservation.State.CONFIRMED) {
            return Outcome.CONFIRMED;
        }
        // Draw requests and the recovery job both hold this row lock while they look at the user's shard.
        Outcome outcome = recordResult.apply(reservation);
        if (outcome != Outcome.RELEASED) {
            reservations.confirm(reservation.id());
            return outcome;
        }
        if (reservation.won() && strategies.restoreStock(reservation.strategyId(), reservation.awardId()) != 1) {
            throw new IllegalStateException("Cannot restore award stock for reservation " + reservation.id());
        }
        reservations.delete(reservation.id());
        return Outcome.RELEASED;
    }
}
