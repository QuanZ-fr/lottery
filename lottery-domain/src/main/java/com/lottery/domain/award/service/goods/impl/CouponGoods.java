package com.lottery.domain.award.service.goods.impl;

import com.lottery.common.Constants;
import com.lottery.domain.award.service.goods.DistributionBase;
import com.lottery.domain.award.service.goods.PrizeFulfillment;
import org.springframework.stereotype.Component;

/**
 * 优惠券商品
 */
@Component
public class CouponGoods extends DistributionBase {

    public CouponGoods(PrizeFulfillment fulfillment) {
        super(fulfillment, Constants.AwardType.CouponGoods);
    }
}
