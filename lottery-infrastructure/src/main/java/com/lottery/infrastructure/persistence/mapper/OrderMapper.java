package com.lottery.infrastructure.persistence.mapper;

import com.lottery.infrastructure.persistence.row.NewOrderRow;
import com.lottery.infrastructure.persistence.row.OrderRow;
import com.lottery.infrastructure.sharding.ShardedTable;
import java.time.LocalDateTime;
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

    List<OrderRow> pendingInvoices(@Param("now") LocalDateTime now);

    OrderRow findByTake(@Param("userId") String userId, @Param("uuid") String uuid);

    List<OrderRow> undeliveredInvoices(@Param("now") LocalDateTime now);

    void claimResend(@Param("userId") String userId, @Param("orderId") long orderId);

    void countResend(@Param("userId") String userId, @Param("orderId") long orderId);

    void hold(@Param("userId") String userId, @Param("orderId") long orderId);

    List<OrderRow> heldOrders(@Param("afterOrderId") long afterOrderId, @Param("limit") int limit);

    int releaseHeld(@Param("userId") String userId, @Param("orderId") long orderId);

    OrderRow findOrder(@Param("userId") String userId, @Param("orderId") long orderId);
}
