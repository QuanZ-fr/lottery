package com.lottery.domain.rule.service.engine;

import com.lottery.common.Constants;
import com.lottery.domain.rule.service.logic.LogicFilter;
import com.lottery.domain.rule.service.logic.impl.UserAgeFilter;
import com.lottery.domain.rule.service.logic.impl.UserGenderFilter;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 规则配置
 */
public class EngineConfig {

    protected static Map<String, LogicFilter> logicFilterMap = new ConcurrentHashMap<>();

    @Resource
    private UserAgeFilter userAgeFilter;
    @Resource
    private UserGenderFilter userGenderFilter;

    @PostConstruct
    public void init() {
        logicFilterMap.put("userAge", userAgeFilter);
        logicFilterMap.put("userGender", userGenderFilter);
    }

}
