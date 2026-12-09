package com.lottery.infrastructure.persistence.mapper;

import com.lottery.infrastructure.persistence.row.AwardRow;
import com.lottery.infrastructure.persistence.row.StrategyAwardRow;
import com.lottery.infrastructure.persistence.row.StrategyRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Strategies, their awards ({@code strategy_detail}) and the award catalogue. */
@Mapper
public interface StrategyMapper {

    void insertStrategy(StrategyRow strategy);

    void insertStrategyAwards(@Param("strategyId") long strategyId, @Param("awards") List<StrategyAwardRow> awards);

    void insertAwards(@Param("awards") List<AwardRow> awards);

    StrategyRow findStrategy(long strategyId);

    List<StrategyAwardRow> findStrategyAwards(long strategyId);

    AwardRow findAward(String awardId);

    List<String> awardsOutOfStock(long strategyId);

    int deductStock(@Param("strategyId") long strategyId, @Param("awardId") String awardId);

    int restoreStock(@Param("strategyId") long strategyId, @Param("awardId") String awardId);
}
