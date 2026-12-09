package com.lottery.infrastructure.dao;

import com.lottery.infrastructure.sharding.ShardBy;
import com.lottery.infrastructure.po.UserTakeActivity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IUserTakeActivityDao {

    void insert(UserTakeActivity userTakeActivity);

    int lockTackActivity(UserTakeActivity userTakeActivity);

    @ShardBy
    UserTakeActivity queryNoConsumedTakeActivityOrder(UserTakeActivity userTakeActivity);

}
