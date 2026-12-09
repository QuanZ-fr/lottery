package cn.itedus.lottery.infrastructure.repository;

import cn.bugstack.middleware.db.router.strategy.IDBRouterStrategy;
import cn.itedus.lottery.common.Constants.GrantState;
import cn.itedus.lottery.domain.award.model.req.GoodsReq;
import cn.itedus.lottery.domain.award.repository.IOrderRepository;
import cn.itedus.lottery.infrastructure.dao.IUserStrategyExportDao;
import cn.itedus.lottery.infrastructure.po.UserStrategyExport;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.BiConsumer;

@Repository
public class OrderRepository implements IOrderRepository {

    private final IUserStrategyExportDao orders;
    private final IDBRouterStrategy router;
    private final TransactionTemplate transaction;

    public OrderRepository(IUserStrategyExportDao orders, IDBRouterStrategy router, TransactionTemplate transaction) {
        this.orders = orders;
        this.router = router;
        this.transaction = transaction;
    }

    @Override
    public void deliverOnce(String userId, Long orderId, String awardId, BiConsumer<Integer, GoodsReq> deliver) {
        try {
            router.doRouter(userId);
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
