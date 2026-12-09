package cn.itedus.lottery.domain.award.service.goods;

import cn.itedus.lottery.common.Constants.AwardType;
import cn.itedus.lottery.domain.award.model.req.GoodsReq;

public interface PrizeFulfillment {

    /**
     * Returns after definitive delivery. The provider must deduplicate on the order ID.
     */
    void deliver(AwardType type, GoodsReq goods);
}
