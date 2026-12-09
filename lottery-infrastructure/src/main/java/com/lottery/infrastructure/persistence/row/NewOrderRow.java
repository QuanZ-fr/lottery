package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.award.GrantState;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.WinningOrder;
import com.lottery.domain.strategy.GrantType;
import java.time.LocalDateTime;

/** Values inserted into {@code user_strategy_export}. {@code uuid} holds the take id, which is unique. */
public record NewOrderRow(
        String userId,
        long activityId,
        long orderId,
        long strategyId,
        int strategyMode,
        int grantType,
        LocalDateTime grantDate,
        int grantState,
        String awardId,
        int awardType,
        String awardName,
        String awardContent,
        String uuid,
        int mqState) {

    public static NewOrderRow of(WinningOrder order) {
        return new NewOrderRow(
                order.userId(),
                order.activityId(),
                order.orderId(),
                order.strategy().strategyId(),
                order.strategy().mode().code(),
                order.strategy().grantType().code(),
                order.strategy().grantDate(),
                // Manual grants wait for an operator from the start.
                (order.strategy().grantType() == GrantType.MANUAL ? GrantState.HELD : GrantState.WAITING).code(),
                order.award().awardId(),
                order.award().type().code(),
                order.award().name(),
                order.award().content(),
                String.valueOf(order.takeId()),
                InvoiceState.PENDING.code());
    }
}
