package cn.itedus.lottery.infrastructure.repository;

import cn.itedus.lottery.domain.strategy.model.vo.DrawReservation;
import cn.itedus.lottery.domain.strategy.repository.IDrawReservationRepository;
import cn.itedus.lottery.domain.strategy.repository.IStrategyRepository;
import cn.itedus.lottery.infrastructure.dao.IDrawReservationDao;
import cn.itedus.lottery.infrastructure.dao.IStrategyDetailDao;
import cn.itedus.lottery.infrastructure.po.StrategyDetail;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

@Repository
public class DrawReservationRepository implements IDrawReservationRepository {

    private final IDrawReservationDao reservations;
    private final IStrategyRepository strategies;
    private final IStrategyDetailDao strategyDetails;
    private final TransactionTemplate transaction;

    public DrawReservationRepository(IDrawReservationDao reservations, IStrategyRepository strategies,
                                     IStrategyDetailDao strategyDetails, TransactionTemplate transaction) {
        this.reservations = reservations;
        this.strategies = strategies;
        this.strategyDetails = strategyDetails;
        this.transaction = transaction;
    }

    @Override
    public DrawReservation reserve(long takeId, String userId, long strategyId, Supplier<String> selectAward) {
        return transaction.execute(status -> {
            reservations.create(takeId, userId, strategyId);
            DrawReservation reservation = reservations.lockByTakeId(takeId);
            if (!userId.equals(reservation.getUserId()) || strategyId != reservation.getStrategyId()) {
                throw new IllegalStateException("Reservation does not match take " + takeId);
            }
            if (reservation.getState() != DrawReservation.State.PREPARING) {
                return reservation;
            }

            String awardId = selectAward.get();
            if (awardId != null && !strategies.deductStock(strategyId, awardId)) {
                awardId = null;
            }
            reservations.saveDecision(reservation.getId(), awardId);
            return new DrawReservation(reservation.getId(), takeId, userId, strategyId, awardId,
                    DrawReservation.State.PENDING);
        });
    }

    @Override
    public Outcome settle(long reservationId, Function<DrawReservation, Outcome> settleOrder) {
        return transaction.execute(status -> resolve(reservations.lockById(reservationId), settleOrder));
    }

    @Override
    public List<Long> expiredReservationIds() {
        return reservations.expiredIds();
    }

    @Override
    public Outcome releaseIfExpired(long reservationId, Function<DrawReservation, Outcome> checkOrder) {
        return transaction.execute(status -> resolve(reservations.lockExpiredById(reservationId), checkOrder));
    }

    private Outcome resolve(DrawReservation reservation, Function<DrawReservation, Outcome> settleOrder) {
        if (reservation == null) {
            return Outcome.RELEASED;
        }
        if (reservation.getState() == DrawReservation.State.CONFIRMED) {
            return Outcome.CONFIRMED;
        }

        // Writers and recovery both lock this reservation before consulting the user shard.
        Outcome outcome = settleOrder.apply(reservation);
        if (outcome != Outcome.RELEASED) {
            reservations.confirm(reservation.getId());
            return outcome;
        }

        if (reservation.getAwardId() != null) {
            StrategyDetail stock = new StrategyDetail();
            stock.setStrategyId(reservation.getStrategyId());
            stock.setAwardId(reservation.getAwardId());
            if (strategyDetails.restoreStock(stock) != 1) {
                throw new IllegalStateException("Cannot restore award stock for reservation " + reservation.getId());
            }
        }
        reservations.delete(reservation.getId());
        return Outcome.RELEASED;
    }
}
