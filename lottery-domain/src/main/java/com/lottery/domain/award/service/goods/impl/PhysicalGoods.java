package com.lottery.domain.award.service.goods.impl;

import com.lottery.common.Constants;
import com.lottery.domain.award.service.goods.DistributionBase;
import com.lottery.domain.award.service.goods.PrizeFulfillment;
import org.springframework.stereotype.Component;

/**
 * 实物发货类商品
 */
@Component
public class PhysicalGoods extends DistributionBase {

    public PhysicalGoods(PrizeFulfillment fulfillment) {
        super(fulfillment, Constants.AwardType.PhysicalGoods);
    }
}
