package com.lottery.infrastructure.dao;

import com.lottery.infrastructure.sharding.ShardBy;
import com.lottery.infrastructure.po.UserTakeActivityCount;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IUserTakeActivityCountDao {

    @ShardBy
    UserTakeActivityCount queryUserTakeActivityCount(UserTakeActivityCount userTakeActivityCountReq);

    void insert(UserTakeActivityCount userTakeActivityCount);

    int updateLeftCount(UserTakeActivityCount userTakeActivityCount);

}
