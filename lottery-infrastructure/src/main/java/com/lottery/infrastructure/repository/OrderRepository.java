package com.lottery.infrastructure.repository;

import com.lottery.domain.support.sharding.ShardRouter;
import com.lottery.common.Constants.GrantState;
import com.lottery.domain.award.model.req.GoodsReq;
import com.lottery.domain.award.repository.IOrderRepository;
import com.lottery.infrastructure.dao.IUserStrategyExportDao;
import com.lottery.infrastructure.po.UserStrategyExport;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.BiConsumer;

@Repository
public class OrderRepository implements IOrderRepository {

    private final IUserStrategyExportDao orders;
    private final ShardRouter router;
    private final TransactionTemplate transaction;

    public OrderRepository(IUserStrategyExportDao orders, ShardRouter router, TransactionTemplate transaction) {
        this.orders = orders;
        this.router = router;
        this.transaction = transaction;
    }

    @Override
    public void deliverOnce(String userId, Long orderId, String awardId, BiConsumer<Integer, GoodsReq> deliver) {
        try {
            router.route(userId);
            transaction.executeWithoutResult(status -> {
                UserStrategyExport order = orders.findForDelivery(userId, orderId);
                if (order == null || !awardId.equals(order.getAwardId())) {
                    throw new IllegalStateException("Cannot match award invoice to order " + orderId);
                }
                if (GrantState.COMPLETE.getCode().equals(order.getGrantState())) {
                    return;
                }

                GoodsReq goods = new GoodsReq(userId, orderId, order.getAwardId(),
                        order.getAwardName(), order.getAwardContent());
                deliver.accept(order.getAwardType(), goods);

                order.setGrantState(GrantState.COMPLETE.getCode());
                if (orders.updateUserAwardState(order) != 1) {
                    throw new IllegalStateException("Cannot mark award complete for order " + orderId);
                }
            });
        } finally {
            router.clear();
        }
    }
}
