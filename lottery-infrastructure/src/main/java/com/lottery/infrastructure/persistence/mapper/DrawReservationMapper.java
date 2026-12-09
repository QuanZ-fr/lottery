package com.lottery.infrastructure.persistence.mapper;

import com.lottery.domain.strategy.DrawReservation;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DrawReservationMapper {

    /** Inserts a PREPARING reservation; does nothing if the take already has one. */
    void create(@Param("takeId") long takeId, @Param("userId") String userId, @Param("strategyId") long strategyId);

    DrawReservation lockByTakeId(long takeId);

    DrawReservation lockById(long id);

    DrawReservation lockExpiredById(long id);

    void saveDecision(@Param("id") long id, @Param("awardId") String awardId);

    void confirm(long id);

    void delete(long id);

    List<Long> expiredIds(@Param("afterId") long afterId, @Param("limit") int limit);
}
