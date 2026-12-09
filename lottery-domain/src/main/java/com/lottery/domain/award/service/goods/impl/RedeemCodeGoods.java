package com.lottery.domain.award.service.goods.impl;

import com.lottery.common.Constants;
import com.lottery.domain.award.service.goods.DistributionBase;
import com.lottery.domain.award.service.goods.PrizeFulfillment;
import org.springframework.stereotype.Component;

/**
 * 兑换码类商品
 */
@Component
public class RedeemCodeGoods extends DistributionBase {

    public RedeemCodeGoods(PrizeFulfillment fulfillment) {
        super(fulfillment, Constants.AwardType.RedeemCodeGoods);
    }
}
