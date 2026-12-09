package cn.itedus.lottery.infrastructure.dao;

import cn.itedus.lottery.domain.strategy.model.vo.DrawReservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface IDrawReservationDao {

    void create(@Param("takeId") long takeId, @Param("userId") String userId,
                @Param("strategyId") long strategyId);

    DrawReservation lockByTakeId(@Param("takeId") long takeId);

    DrawReservation lockById(@Param("id") long id);

    DrawReservation lockExpiredById(@Param("id") long id);

    void saveDecision(@Param("id") long id, @Param("awardId") String awardId);

    void confirm(@Param("id") long id);

    void delete(@Param("id") long id);

    List<Long> expiredIds();
}
