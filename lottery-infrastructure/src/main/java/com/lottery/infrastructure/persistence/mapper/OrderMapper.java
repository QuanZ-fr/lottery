package com.lottery.infrastructure.persistence.mapper;

import com.lottery.infrastructure.persistence.row.NewOrderRow;
import com.lottery.infrastructure.persistence.row.OrderRow;
import com.lottery.infrastructure.sharding.ShardedTable;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** {@code user_strategy_export}, split into several tables in each user database. */
@Mapper
@ShardedTable("user_strategy_export")
public interface OrderMapper {

    void insert(NewOrderRow order);

    boolean hasRecordedDraw(@Param("userId") String userId, @Param("uuid") String uuid);

    OrderRow lockForDelivery(@Param("userId") String userId, @Param("orderId") long orderId);

    int markDelivered(@Param("userId") String userId, @Param("orderId") long orderId, @Param("awardId") String awardId);

    void markInvoice(@Param("userId") String userId, @Param("orderId") long orderId, @Param("state") int state);

    List<OrderRow> pendingInvoices();

    OrderRow findByTake(@Param("userId") String userId, @Param("uuid") String uuid);

    List<OrderRow> undeliveredInvoices();

    void markResent(@Param("userId") String userId, @Param("orderId") long orderId);
}
