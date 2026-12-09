package com.lottery.domain.award;

import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;

/** Winning orders, stored in the user's shard. Each order also acts as the outbox record of its invoice. */
public interface OrderRepository {

    /**
     * Marks the participation as drawn and saves the order in one transaction.
     *
     * @return {@code false} if the participation was already drawn or the order already exists
     */
    boolean recordWin(WinningOrder order);

    boolean hasRecordedDraw(String userId, long takeId);

    /** The prize won by the participation, or empty if it did not win. */
    Optional<Award> findPrize(String userId, long takeId);

    /**
     * Locks the order, calls {@code deliver} unless it is already delivered, held for an operator or not yet due,
     * then marks it delivered and commits. A failure in {@code deliver} rolls back and leaves the order pending.
     *
     * @throws IllegalStateException when no order matches the user, order id and award
     */
    DeliveryResult deliverOnce(
            String userId, long orderId, String awardId, BiConsumer<AwardType, DeliveryRequest> deliver);

    /** Records the outcome of publishing the invoice. A published invoice is never marked failed afterwards. */
    void markInvoice(String userId, long orderId, InvoiceState state);

    /**
     * Due orders whose invoice failed or was never published, from every shard. Held orders are left out. An
     * order that cannot be read as an invoice (an award type this version does not know) is held instead, so
     * that it does not stop the others.
     */
    List<Invoice> pendingInvoices();

    /**
     * Due orders published long ago but still not delivered, from every shard: the consumer gave up on them (dead
     * letter) or the message was lost. Each one is claimed now, so it comes back only after the same delay. An
     * order whose invoice already reached Kafka again {@code maxResends} times is held for an operator instead.
     */
    UndeliveredInvoices claimUndeliveredInvoices(int maxResends);

    /**
     * Counts one more resend of the order's invoice, once Kafka has acknowledged it, and gives the consumer the
     * full delay from now. A resend refused before reaching Kafka (send queue full, Kafka down) is not counted:
     * it says nothing about the delivery itself.
     */
    void countResend(String userId, long orderId);

    /** Orders held for an operator with an id above {@code afterOrderId}, in id order, from every shard. */
    List<OrderView> heldOrders(long afterOrderId, int limit);

    Optional<OrderView> findOrder(String userId, long orderId);

    /**
     * Gives a held order back to automatic delivery, with its resends counted from zero.
     *
     * @return its invoice, to publish, or empty if the user has no such order held
     * @throws com.lottery.domain.shared.LotteryException {@code INVALID_ORDER} if its award type is unknown: the
     *     order has to be corrected first
     */
    Optional<Invoice> releaseHeld(String userId, long orderId);
}
