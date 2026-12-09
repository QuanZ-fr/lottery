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
     * Locks the order, calls {@code deliver} unless it is already delivered, then marks it delivered and commits.
     * A failure in {@code deliver} rolls back and leaves the order pending.
     *
     * @throws IllegalStateException when no order matches the user, order id and award
     */
    DeliveryResult deliverOnce(
            String userId, long orderId, String awardId, BiConsumer<AwardType, DeliveryRequest> deliver);

    /** Records the outcome of publishing the invoice. A published invoice is never marked failed afterwards. */
    void markInvoice(String userId, long orderId, InvoiceState state);

    /** Orders whose invoice failed or was never published, from every shard. */
    List<Invoice> pendingInvoices();

    /**
     * Orders published long ago but still not delivered, from every shard: the consumer gave up on them (dead
     * letter) or the message was lost. Each one returned is marked as resent now, so it comes back only after
     * the same delay.
     */
    List<Invoice> claimUndeliveredInvoices();
}
