package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.Invoice;

/** The part of a {@code user_strategy_export} row needed to deliver its prize. */
public record OrderRow(
        String userId,
        long orderId,
        String awardId,
        int awardType,
        String awardName,
        String awardContent,
        Integer grantState) {

    public boolean delivered() {
        return grantState != null && grantState == 1;
    }

    public Award toAward() {
        return new Award(awardId, AwardType.fromCode(awardType), awardName, awardContent);
    }

    public Invoice toInvoice() {
        return new Invoice(orderId, userId, awardId, AwardType.fromCode(awardType), awardName, awardContent);
    }
}
