package com.lottery.infrastructure.persistence;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryRequest;
import com.lottery.domain.award.DeliveryResult;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.award.UndeliveredInvoices;
import com.lottery.domain.award.WinningOrder;
import com.lottery.infrastructure.persistence.mapper.OrderMapper;
import com.lottery.infrastructure.persistence.mapper.ParticipationMapper;
import com.lottery.infrastructure.persistence.row.NewOrderRow;
import com.lottery.infrastructure.persistence.row.OrderRow;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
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
    private final Clock clock;

    public MyBatisOrderRepository(
            OrderMapper orders, ParticipationMapper participations, ShardTransactions shards, Clock clock) {
        this.orders = orders;
        this.participations = participations;
        this.shards = shards;
        this.clock = clock;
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
                return new DeliveryResult(type, DeliveryResult.Status.ALREADY_DELIVERED);
            }
            if (!order.due(now())) {
                // A message published early (an old version, or a bug) must not deliver a held or scheduled prize.
                return new DeliveryResult(type, DeliveryResult.Status.NOT_DUE);
            }
            deliver.accept(
                    type,
                    new DeliveryRequest(orderId, userId, order.awardId(), order.awardName(), order.awardContent()));
            if (orders.markDelivered(userId, orderId, awardId) != 1) {
                throw new IllegalStateException("Cannot mark order " + orderId + " as delivered");
            }
            return new DeliveryResult(type, DeliveryResult.Status.DELIVERED);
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
    public void countResend(String userId, long orderId) {
        shards.forUser(userId, status -> {
            orders.countResend(userId, orderId);
            return null;
        });
    }

    @Override
    public UndeliveredInvoices claimUndeliveredInvoices(int maxResends) {
        List<Invoice> toResend = new ArrayList<>();
        List<Invoice> held = new ArrayList<>();
        LocalDateTime now = now();
        shards.router()
                .all()
                .forEach(location -> shards.in(location, status -> {
                    for (OrderRow row : orders.undeliveredInvoices(now)) {
                        if (row.deliveryResends() >= maxResends) {
                            orders.hold(row.userId(), row.orderId());
                            held.add(row.toInvoice());
                        } else {
                            orders.claimResend(row.userId(), row.orderId());
                            toResend.add(row.toInvoice());
                        }
                    }
                    return null;
                }));
        return new UndeliveredInvoices(toResend, held);
    }

    @Override
    public List<Invoice> pendingInvoices() {
        LocalDateTime now = now();
        return shards.router()
                .all()
                .flatMap(location -> shards.in(location, status -> orders.pendingInvoices(now)).stream())
                .map(OrderRow::toInvoice)
                .toList();
    }

    @Override
    public List<Invoice> heldInvoices(int limit) {
        return shards.router()
                .all()
                .flatMap(location -> shards.in(location, status -> orders.heldInvoices(limit)).stream())
                .sorted(Comparator.comparing(OrderRow::orderId))
                .limit(limit)
                .map(OrderRow::toInvoice)
                .toList();
    }

    @Override
    public Optional<Invoice> releaseHeld(String userId, long orderId) {
        return Optional.ofNullable(shards.forUser(
                        userId,
                        status -> orders.releaseHeld(userId, orderId) == 1 ? orders.findOrder(userId, orderId) : null))
                .map(OrderRow::toInvoice);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
