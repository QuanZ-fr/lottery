package cn.itedus.lottery.domain.strategy.repository;

import cn.itedus.lottery.domain.strategy.model.vo.DrawReservation;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public interface IDrawReservationRepository {

    enum Outcome {
        RECORDED, CONFIRMED, RELEASED
    }

    DrawReservation reserve(long takeId, String userId, long strategyId, Supplier<String> selectAward);

    Outcome settle(long reservationId, Function<DrawReservation, Outcome> settleOrder);

    List<Long> expiredReservationIds();

    Outcome releaseIfExpired(long reservationId, Function<DrawReservation, Outcome> checkOrder);
}
