package com.lottery.infrastructure.cache;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityStock;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.OptionalInt;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Counts the participations taken in each activity in Redis. Each check-and-increment runs as one Lua script,
 * which Redis executes atomically, so concurrent requests on any instance can never oversell.
 *
 * <p>The counter starts from the database value the first time it is used, so it survives a Redis flush
 * (minus the participations not yet synced to the database), and expires one day after the activity ends.
 */
@Component
public class RedisActivityStock implements ActivityStock {

    private static final RedisScript<Long> TAKE = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 then
              redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[3])
            end
            local used = redis.call('INCR', KEYS[1])
            if used > tonumber(ARGV[2]) then
              redis.call('DECR', KEYS[1])
              return -1
            end
            return tonumber(ARGV[2]) - used
            """, Long.class);

    private static final RedisScript<Long> GIVE_BACK = RedisScript.of("""
            if tonumber(redis.call('GET', KEYS[1]) or '0') > 0 then
              return redis.call('DECR', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    public RedisActivityStock(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    @Override
    public OptionalInt take(Activity activity) {
        long usedInDatabase = (long) activity.stockCount() - activity.stockSurplusCount();
        Duration ttl =
                Duration.between(LocalDateTime.now(clock), activity.endTime()).plusDays(1);
        Long remaining = redis.execute(
                TAKE,
                List.of(key(activity.activityId())),
                String.valueOf(usedInDatabase),
                String.valueOf(activity.stockCount()),
                String.valueOf(Math.max(60, ttl.toSeconds())));
        return remaining == null || remaining < 0 ? OptionalInt.empty() : OptionalInt.of(remaining.intValue());
    }

    @Override
    public void giveBack(long activityId) {
        redis.execute(GIVE_BACK, List.of(key(activityId)));
    }

    static String key(long activityId) {
        return "lottery:activity:" + activityId + ":stock-used";
    }
}
