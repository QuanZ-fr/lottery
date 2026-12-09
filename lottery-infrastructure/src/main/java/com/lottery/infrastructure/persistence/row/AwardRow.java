package com.lottery.infrastructure.persistence.row;

import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;

/** Row of {@code award}. */
public record AwardRow(String awardId, int awardType, String awardName, String awardContent) {

    public static AwardRow of(Award award) {
        return new AwardRow(award.awardId(), award.type().code(), award.name(), award.content());
    }

    public Award toAward() {
        return new Award(awardId, AwardType.fromCode(awardType), awardName, awardContent);
    }
}
