package com.lottery.infrastructure.persistence;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryRequest;
import com.lottery.domain.award.DeliveryResult;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.award.WinningOrder;
import com.lottery.infrastructure.persistence.mapper.OrderMapper;
import com.lottery.infrastructure.persistence.mapper.ParticipationMapper;
import com.lottery.infrastructure.persistence.row.NewOrderRow;
import com.lottery.infrastructure.persistence.row.OrderRow;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisOrderRepository implements OrderRepository {

    private final OrderMapper orders;
    private final ParticipationMapper participations;
    private final ShardTransactions shards;

    public MyBatisOrderRepository(OrderMapper orders, ParticipationMapper participations, ShardTransactions shards) {
        this.orders = orders;
        this.participations = participations;
        this.shards = shards;
    }

    @Override
    public boolean recordWin(WinningOrder order) {
        return shards.forUser(order.userId(), status -> {
            if (participations.markDrawn(order.userId(), order.activityId(), order.takeId()) == 0) {
                status.setRollbackOnly();
                return false;
            }
            try {
                orders.insert(NewOrderRow.of(order));
                return true;
            } catch (DuplicateKeyException e) {
                status.setRollbackOnly();
                return false;
            }
        });
    }

    @Override
    public boolean hasRecordedDraw(String userId, long takeId) {
        return shards.forUser(userId, status -> orders.hasRecordedDraw(userId, String.valueOf(takeId)));
    }

    @Override
    public Optional<Award> findPrize(String userId, long takeId) {
        return Optional.ofNullable(shards.forUser(userId, status -> orders.findByTake(userId, String.valueOf(takeId))))
                .map(OrderRow::toAward);
    }

    @Override
    public DeliveryResult deliverOnce(
            String userId, long orderId, String awardId, BiConsumer<AwardType, DeliveryRequest> deliver) {
        // Returns after the shard transaction has committed.
        return shards.forUser(userId, status -> {
            OrderRow order = orders.lockForDelivery(userId, orderId);
            if (order == null || !awardId.equals(order.awardId())) {
                throw new IllegalStateException("No order " + orderId + " with award " + awardId + " for this user");
            }
            AwardType type = AwardType.fromCode(order.awardType());
            if (order.delivered()) {
                return new DeliveryResult(type, true);
            }
            deliver.accept(
                    type,
                    new DeliveryRequest(orderId, userId, order.awardId(), order.awardName(), order.awardContent()));
            if (orders.markDelivered(userId, orderId, awardId) != 1) {
                throw new IllegalStateException("Cannot mark order " + orderId + " as delivered");
            }
            return new DeliveryResult(type, false);
        });
    }

    @Override
    public void markInvoice(String userId, long orderId, InvoiceState state) {
        shards.forUser(userId, status -> {
            orders.markInvoice(userId, orderId, state.code());
            return null;
        });
    }

    @Override
    public List<Invoice> claimUndeliveredInvoices() {
        return shards.router()
                .all()
                .flatMap(location -> shards
                        .in(location, status -> {
                            List<OrderRow> rows = orders.undeliveredInvoices();
                            rows.forEach(row -> orders.markResent(row.userId(), row.orderId()));
                            return rows;
                        })
                        .stream())
                .map(OrderRow::toInvoice)
                .toList();
    }

    @Override
    public List<Invoice> pendingInvoices() {
        return shards.router()
                .all()
                .flatMap(location -> shards.in(location, status -> orders.pendingInvoices()).stream())
                .map(OrderRow::toInvoice)
                .toList();
    }
}
