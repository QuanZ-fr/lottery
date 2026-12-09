package com.lottery.infrastructure.persistence.mapper;

import com.lottery.domain.activity.NewTake;
import com.lottery.infrastructure.persistence.row.RecordedTakeRow;
import com.lottery.infrastructure.persistence.row.TakeRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** {@code user_take_activity} and {@code user_take_activity_count}, in the user's database. */
@Mapper
public interface ParticipationMapper {

    TakeRow findUnfinished(@Param("userId") String userId, @Param("activityId") long activityId);

    RecordedTakeRow findByRequestKey(@Param("userId") String userId, @Param("requestKey") String requestKey);

    Integer takeState(@Param("userId") String userId, @Param("takeId") long takeId);

    void lockStockTake(@Param("userId") String userId, @Param("takeId") long takeId);

    boolean stockTakeReleased(@Param("userId") String userId, @Param("takeId") long takeId);

    void markStockTakeReleased(@Param("userId") String userId, @Param("takeId") long takeId);

    void deleteStockGuard(@Param("userId") String userId, @Param("takeId") long takeId);

    Integer participationsLeft(@Param("userId") String userId, @Param("activityId") long activityId);

    long countTakes(@Param("activityId") long activityId);

    void insertCount(@Param("take") NewTake take);

    int decrementLeft(@Param("userId") String userId, @Param("activityId") long activityId);

    void insertTake(@Param("take") NewTake take, @Param("uuid") String uuid);

    int markDrawn(@Param("userId") String userId, @Param("activityId") long activityId, @Param("takeId") long takeId);
}
