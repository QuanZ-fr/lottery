package com.lottery.infrastructure.persistence.mapper;

import com.lottery.infrastructure.persistence.row.StockHoldRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** {@code activity_stock_claim} and the claimed count of {@code activity}, in the main database. */
@Mapper
public interface StockLedgerMapper {

    int insertClaim(@Param("activityId") long activityId, @Param("userId") String userId, @Param("takeId") long takeId);

    int countUnit(@Param("activityId") long activityId);

    Boolean ledgerReady(@Param("activityId") long activityId);

    List<StockHoldRow> openClaims(@Param("activityId") long activityId);

    int startLedger(@Param("activityId") long activityId, @Param("claimed") long claimed);

    int deleteClaim(@Param("activityId") long activityId, @Param("userId") String userId, @Param("takeId") long takeId);

    int uncountUnit(@Param("activityId") long activityId);

    int confirmClaim(
            @Param("activityId") long activityId, @Param("userId") String userId, @Param("takeId") long takeId);

    List<StockHoldRow> unconfirmedClaims(
            @Param("activityId") long activityId, @Param("olderThanSeconds") long olderThanSeconds);
}
