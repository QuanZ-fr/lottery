package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.GrantState;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.OrderView;
import com.lottery.domain.strategy.GrantType;
import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * The part of a {@code user_strategy_export} row needed to deliver its prize. Rows of earlier versions can have
 * no grant type or state: they are delivered at once.
 */
public record OrderRow(
        String userId,
        long orderId,
        String awardId,
        int awardType,
        String awardName,
        String awardContent,
        Integer grantType,
        LocalDateTime grantDate,
        Integer grantState,
        int deliveryResends) {

    public boolean delivered() {
        return grantState != null && grantState == GrantState.DELIVERED.code();
    }

    /** Not held for an operator, and its grant date (scheduled grants only) has come. */
    public boolean due(LocalDateTime now) {
        boolean held = grantState != null && grantState == GrantState.HELD.code();
        boolean scheduledLater = grantType != null
                && grantType == GrantType.SCHEDULED.code()
                && grantDate != null
                && grantDate.isAfter(now);
        return !held && !scheduledLater;
    }

    public boolean knownAwardType() {
        return Arrays.stream(AwardType.values()).anyMatch(type -> type.code() == awardType);
    }

    public OrderView toView() {
        String type = knownAwardType() ? AwardType.fromCode(awardType).name() : "UNKNOWN(" + awardType + ")";
        return new OrderView(
                orderId, userId, awardId, awardName, type, GrantState.fromCode(grantState), deliveryResends);
    }

    public Award toAward() {
        return new Award(awardId, AwardType.fromCode(awardType), awardName, awardContent);
    }

    public Invoice toInvoice() {
        return new Invoice(orderId, userId, awardId, AwardType.fromCode(awardType), awardName, awardContent);
    }
}
