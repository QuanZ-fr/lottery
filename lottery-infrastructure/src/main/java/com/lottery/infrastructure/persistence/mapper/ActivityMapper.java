package com.lottery.infrastructure.persistence.mapper;

import com.lottery.infrastructure.persistence.row.ActivityRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ActivityMapper {

    void insert(ActivityRow activity);

    ActivityRow findById(long activityId);

    int changeState(@Param("activityId") long activityId, @Param("from") int from, @Param("to") int to);

    List<ActivityRow> findScheduled(@Param("after") long afterActivityId, @Param("limit") int limit);

    long count(@Param("activityId") Long activityId, @Param("name") String name, @Param("creator") String creator);

    List<ActivityRow> search(
            @Param("activityId") Long activityId,
            @Param("name") String name,
            @Param("creator") String creator,
            @Param("offset") long offset,
            @Param("limit") int limit);

    void lowerStockSurplus(@Param("activityId") long activityId, @Param("surplus") int surplus);

    void storeStockSurplus(@Param("activityId") long activityId, @Param("surplus") int surplus);
}
