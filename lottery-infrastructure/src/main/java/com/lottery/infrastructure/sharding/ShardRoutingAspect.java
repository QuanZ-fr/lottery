package com.lottery.infrastructure.sharding;

import com.lottery.domain.support.sharding.ShardRouter;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;

/**
 * Applies {@link ShardBy}. A route set by the caller wins, and only a route set here is cleared here,
 * so a service can route once and call several mappers inside one transaction.
 */
@Aspect
public class ShardRoutingAspect {

    private final ShardRouter router;

    public ShardRoutingAspect(ShardRouter router) {
        this.router = router;
    }

    @Around("@annotation(shardBy)")
    public Object route(ProceedingJoinPoint call, ShardBy shardBy) throws Throwable {
        if (ShardContext.isRouted()) {
            return call.proceed();
        }
        router.route(userId(call.getArgs(), shardBy.key()));
        try {
            return call.proceed();
        } finally {
            router.clear();
        }
    }

    private static String userId(Object[] args, String key) {
        if (args.length == 1 && args[0] instanceof String userId) {
            return userId;
        }
        for (Object arg : args) {
            if (arg == null) {
                continue;
            }
            Field field = ReflectionUtils.findField(arg.getClass(), key);
            if (field != null) {
                ReflectionUtils.makeAccessible(field);
                Object value = ReflectionUtils.getField(field, arg);
                if (value != null) {
                    return value.toString();
                }
            }
        }
        throw new IllegalArgumentException("No shard key '" + key + "' in mapper arguments");
    }
}
