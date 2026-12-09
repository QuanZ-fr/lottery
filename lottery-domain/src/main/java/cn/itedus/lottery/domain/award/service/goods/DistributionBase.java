package cn.itedus.lottery.domain.award.service.goods;

import cn.itedus.lottery.common.Constants;
import cn.itedus.lottery.domain.award.model.req.GoodsReq;
import cn.itedus.lottery.domain.award.model.res.DistributionRes;

public abstract class DistributionBase implements IDistributionGoods {

    private final PrizeFulfillment fulfillment;
    private final Constants.AwardType type;

    protected DistributionBase(PrizeFulfillment fulfillment, Constants.AwardType type) {
        this.fulfillment = fulfillment;
        this.type = type;
    }

    @Override
    public final DistributionRes doDistribution(GoodsReq goods) {
        fulfillment.deliver(type, goods);
        return new DistributionRes(goods.getuId(), Constants.AwardState.SUCCESS.getCode(),
                Constants.AwardState.SUCCESS.getInfo());
    }
}
