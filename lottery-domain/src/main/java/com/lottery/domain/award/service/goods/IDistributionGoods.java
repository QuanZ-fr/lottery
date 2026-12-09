package com.lottery.domain.award.service.goods;

import com.lottery.domain.award.model.req.GoodsReq;
import com.lottery.domain.award.model.res.DistributionRes;

public interface IDistributionGoods {

    DistributionRes doDistribution(GoodsReq req);

}
