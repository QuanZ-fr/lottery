package cn.itedus.lottery.domain.award.service.goods.impl;

import cn.itedus.lottery.common.Constants;
import cn.itedus.lottery.domain.award.service.goods.DistributionBase;
import cn.itedus.lottery.domain.award.service.goods.PrizeFulfillment;
import org.springframework.stereotype.Component;

/**
 * @description: 兑换码类商品
 * @author: 小傅哥，微信：fustack
 * @date: 2021/9/4
 * @github: https://github.com/fuzhengwei
 * @Copyright: 公众号：bugstack虫洞栈 | 博客：https://bugstack.cn - 沉淀、分享、成长，让自己和他人都能有所收获！
 */
@Component
public class RedeemCodeGoods extends DistributionBase {

    public RedeemCodeGoods(PrizeFulfillment fulfillment) {
        super(fulfillment, Constants.AwardType.RedeemCodeGoods);
    }
}
