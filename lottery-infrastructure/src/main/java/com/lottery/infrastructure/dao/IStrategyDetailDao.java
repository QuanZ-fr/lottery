package com.lottery.infrastructure.dao;

import com.lottery.infrastructure.po.StrategyDetail;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface IStrategyDetailDao {

    List<StrategyDetail> queryStrategyDetailList(Long strategyId);

    List<String> queryNoStockStrategyAwardList(Long strategyId);

    int deductStock(StrategyDetail strategyDetailReq);

    int restoreStock(StrategyDetail strategyDetailReq);

    void insertList(List<StrategyDetail> list);

}
