package com.lottery.infrastructure.dao;

import com.lottery.infrastructure.sharding.ShardBy;
import com.lottery.infrastructure.sharding.ShardedTable;
import com.lottery.infrastructure.po.UserStrategyExport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户策略计算结果表DAO
 */
@Mapper
@ShardedTable
public interface IUserStrategyExportDao {

    /**
     * 新增数据
     * @param userStrategyExport 用户策略
     */
    @ShardBy
    void insert(UserStrategyExport userStrategyExport);

    // Callers establish the shard route before starting the transaction.
    boolean hasRecordedDraw(@Param("uId") String uId, @Param("uuid") String uuid);

    UserStrategyExport findForDelivery(@Param("uId") String uId, @Param("orderId") Long orderId);

    /**
     * 查询数据
     * @param uId 用户ID
     * @return 用户策略
     */
    @ShardBy
    UserStrategyExport queryUserStrategyExportByUId(String uId);

    /**
     * 更新发奖状态
     * @param userStrategyExport 发奖信息
     */
    int updateUserAwardState(UserStrategyExport userStrategyExport);

    /**
     * 更新发送MQ状态
     * @param userStrategyExport 发送消息
     */
    @ShardBy
    void updateInvoiceMqState(UserStrategyExport userStrategyExport);

    /**
     * 扫描发货单 MQ 状态，把未发送 MQ 的单子扫描出来，做补偿
     *
     * @return 发货单
     */
    List<UserStrategyExport> scanInvoiceMqState();

}
