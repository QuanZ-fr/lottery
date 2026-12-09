package cn.itedus.lottery.domain.award.repository;

import cn.itedus.lottery.domain.award.model.req.GoodsReq;

import java.util.function.BiConsumer;

public interface IOrderRepository {

    /**
     * Serializes delivery of an order and skips orders already marked complete.
     * A remote provider must also deduplicate requests using the order ID.
     */
    void deliverOnce(String userId, Long orderId, String awardId, BiConsumer<Integer, GoodsReq> deliver);
}
