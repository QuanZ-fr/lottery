package com.lottery.infrastructure.persistence;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryRequest;
import com.lottery.domain.award.DeliveryResult;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.award.OrderView;
import com.lottery.domain.award.UndeliveredInvoices;
import com.lottery.domain.award.WinningOrder;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisOrderRepository implements OrderRepository {

    private static final Logger log = LoggerFactory.getLogger(MyBatisOrderRepository.class);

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
        // Also restarts the 30 minutes the consumer has before the order counts as undelivered again.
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
                        Optional<Invoice> invoice = invoiceOrHold(row);
                        if (invoice.isEmpty()) {
                            continue;
                        }
                        if (row.deliveryResends() >= maxResends) {
                            orders.hold(row.userId(), row.orderId());
                            held.add(invoice.get());
                        } else {
                            orders.claimResend(row.userId(), row.orderId());
                            toResend.add(invoice.get());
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
                .flatMap(location -> shards
                        .in(location, status -> orders.pendingInvoices(now).stream()
                                .map(this::invoiceOrHold)
                                .flatMap(Optional::stream)
                                .toList())
                        .stream())
                .toList();
    }

    @Override
    public List<OrderView> heldOrders(long afterOrderId, int limit) {
        // Each table returns its first rows after the cursor; the smallest ids overall are among them.
        return shards.router()
                .all()
                .flatMap(location -> shards.in(location, status -> orders.heldOrders(afterOrderId, limit)).stream())
                .sorted(Comparator.comparing(OrderRow::orderId))
                .limit(limit)
                .map(OrderRow::toView)
                .toList();
    }

    @Override
    public Optional<OrderView> findOrder(String userId, long orderId) {
        return Optional.ofNullable(shards.forUser(userId, status -> orders.findOrder(userId, orderId)))
                .map(OrderRow::toView);
    }

    @Override
    public Optional<Invoice> releaseHeld(String userId, long orderId) {
        return Optional.ofNullable(shards.forUser(userId, status -> {
                    OrderRow order = orders.findOrder(userId, orderId);
                    if (order != null && !order.knownAwardType()) {
                        throw new LotteryException(
                                ErrorCode.INVALID_ORDER,
                                "Order " + orderId + " has an unknown award type; correct it before releasing it");
                    }
                    return orders.releaseHeld(userId, orderId) == 1 ? order : null;
                }))
                .map(OrderRow::toInvoice);
    }

    /** The order as an invoice; an order this version cannot read is held for an operator instead. */
    private Optional<Invoice> invoiceOrHold(OrderRow row) {
        if (row.knownAwardType()) {
            return Optional.of(row.toInvoice());
        }
        log.error(
                "Order {} has unknown award type {}: held for an operator instead of sent",
                row.orderId(),
                row.awardType());
        orders.hold(row.userId(), row.orderId());
        return Optional.empty();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
