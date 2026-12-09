package com.lottery.application.award;

import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Orders held for an operator: prizes of manual grants, and prizes automatic delivery gave up on. Releasing one
 * sends its invoice again, with a fresh count of resends.
 */
@Service
public class OrderAdminService {

    private static final Logger log = LoggerFactory.getLogger(OrderAdminService.class);
    private static final int MAX_LISTED = 100;

    private final OrderRepository orders;
    private final LotteryEventPublisher events;

    public OrderAdminService(OrderRepository orders, LotteryEventPublisher events) {
        this.orders = orders;
        this.events = events;
    }

    /** At most 100 held orders, in id order. */
    public List<Invoice> held() {
        return orders.heldInvoices(MAX_LISTED);
    }

    public void release(String userId, long orderId, String operator) {
        Invoice invoice = orders.releaseHeld(userId, orderId)
                .orElseThrow(
                        () -> new LotteryException(ErrorCode.ORDER_NOT_HELD, "The user has no held order " + orderId));
        log.info("Order {} released for delivery by {}", orderId, operator);
        events.publishInvoice(invoice);
    }
}
