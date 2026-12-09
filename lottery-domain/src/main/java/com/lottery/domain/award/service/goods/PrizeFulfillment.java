package com.lottery.domain.award.service.goods;

import com.lottery.common.Constants.AwardType;
import com.lottery.domain.award.model.req.GoodsReq;

public interface PrizeFulfillment {

    /**
     * Returns after definitive delivery. The provider must deduplicate on the order ID.
     */
    void deliver(AwardType type, GoodsReq goods);
}
