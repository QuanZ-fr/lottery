package com.lottery.infrastructure.dao;

import com.lottery.infrastructure.sharding.ShardBy;
import com.lottery.infrastructure.sharding.ShardedTable;
import com.lottery.infrastructure.po.UserStrategyExport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
@ShardedTable
public interface IUserStrategyExportDao {

    @ShardBy
    void insert(UserStrategyExport userStrategyExport);

    // Callers establish the shard route before starting the transaction.
    boolean hasRecordedDraw(@Param("uId") String uId, @Param("uuid") String uuid);

    UserStrategyExport findForDelivery(@Param("uId") String uId, @Param("orderId") Long orderId);

    @ShardBy
    UserStrategyExport queryUserStrategyExportByUId(String uId);

    int updateUserAwardState(UserStrategyExport userStrategyExport);

    @ShardBy
    void updateInvoiceMqState(UserStrategyExport userStrategyExport);

    List<UserStrategyExport> scanInvoiceMqState();

}
