package com.lottery.infrastructure.cache;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityStock;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.StockUsage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Counts the participations taken in each activity in Redis, with two keys per activity:
 *
 * <ul>
 *   <li>{@code stock-used}: units taken, compared with the activity's stock;
 *   <li>{@code stock-in-flight}: a sorted set of the units taken but not yet confirmed, scored by time.
 * </ul>
 *
 * <p>Each change runs as one Lua script, which Redis executes atomically, so concurrent requests on any instance
 * can never oversell, and a unit is given back at most once.
 *
 * <p>When the counter is missing (first use, or Redis lost its data) it is rebuilt from the user databases,
 * never from the displayed remaining stock, which can lag: recorded participations plus the takes that hold a
 * unit without having recorded it yet. Each take writes that hold before it calls Redis, so units in flight
 * when Redis lost its data are counted too.
 */
@Component
public class RedisActivityStock implements ActivityStock {

    private static final Logger log = LoggerFactory.getLogger(RedisActivityStock.class);
    private static final long MISSING = -2;
    private static final long SOLD_OUT = -1;
    private static final int MAX_REBUILD_ATTEMPTS = 3;
    /** A rebuild reading the shards for longer than this is discarded and started again. */
    private static final Duration REBUILD_TICKET_TTL = Duration.ofMinutes(1);

    private static final RedisScript<Long> TAKE = RedisScript.of("""
            local used = redis.call('GET', KEYS[1])
            if not used then
              return -2
            end
            if redis.call('ZSCORE', KEYS[2], ARGV[2]) then
              -- Counted by a rebuild. Holds can exceed the stock (a take refused by the lost counter, a stopped
              -- request): refuse then, and recovery releases the unit.
              if tonumber(used) > tonumber(ARGV[1]) then
                return -1
              end
              return tonumber(ARGV[1]) - tonumber(used)
            end
            if tonumber(used) >= tonumber(ARGV[1]) then
              return -1
            end
            used = redis.call('INCR', KEYS[1])
            redis.call('ZADD', KEYS[2], ARGV[3], ARGV[2])
            redis.call('EXPIRE', KEYS[2], ARGV[4])
            return tonumber(ARGV[1]) - used
            """, Long.class);

    /**
     * Sets the counter if still missing and if the caller's rebuild ticket is still the current one; held takes
     * become in-flight units that recovery settles later. Returns 1 when set, 0 when another rebuild already set
     * it, -1 when the ticket is gone or replaced: Redis lost its data again, or another rebuild started later
     * with a newer snapshot. The caller's snapshot may then miss participations recorded meanwhile.
     */
    private static final RedisScript<Long> REBUILD = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 1 then
              return 0
            end
            if redis.call('GET', KEYS[3]) ~= ARGV[4] then
              return -1
            end
            redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
            redis.call('DEL', KEYS[2])
            for i = 5, #ARGV do
              redis.call('ZADD', KEYS[2], ARGV[3], ARGV[i])
            end
            if #ARGV >= 5 then
              redis.call('EXPIRE', KEYS[2], ARGV[2])
            end
            redis.call('DEL', KEYS[3])
            return 1
            """, Long.class);

    private static final RedisScript<Long> GIVE_BACK = RedisScript.of("""
            if redis.call('ZREM', KEYS[2], ARGV[1]) == 1
                and tonumber(redis.call('GET', KEYS[1]) or '0') > 0 then
              redis.call('DECR', KEYS[1])
              return 1
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ParticipationRepository participations;
    private final Clock clock;

    public RedisActivityStock(StringRedisTemplate redis, ParticipationRepository participations, Clock clock) {
        this.redis = redis;
        this.participations = participations;
        this.clock = clock;
    }

    @Override
    public OptionalInt take(Activity activity, TakeRef take) {
        long remaining = runTake(activity, take);
        for (int attempt = 0; remaining == MISSING && attempt < MAX_REBUILD_ATTEMPTS; attempt++) {
            rebuild(activity);
            remaining = runTake(activity, take);
        }
        if (remaining == MISSING) {
            throw new IllegalStateException("Stock counter of activity " + activity.activityId() + " is unavailable");
        }
        return remaining == SOLD_OUT ? OptionalInt.empty() : OptionalInt.of((int) remaining);
    }

    /**
     * Counts recorded participations and held takes. Every take holds its unit in the database before it calls
     * Redis, so a take still in progress is either in this count or takes its unit from the rebuilt counter.
     * If it is in the count, its own take script finds it in flight and does not count it twice.
     *
     * <p>The ticket is written before the snapshot is read, and the counter is only set if the ticket is still
     * there: so no data loss happened between the snapshot and the write, and no later rebuild replaced it.
     */
    private void rebuild(Activity activity) {
        long activityId = activity.activityId();
        String ticket = UUID.randomUUID().toString();
        redis.opsForValue().set(rebuildKey(activityId), ticket, REBUILD_TICKET_TTL);
        StockUsage usage = participations.stockUsage(activityId);
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(usage.used()));
        args.add(String.valueOf(ttl(activity).toSeconds()));
        args.add(String.valueOf(clock.millis()));
        args.add(ticket);
        usage.held().forEach(take -> args.add(member(take)));
        Long rebuilt = redis.execute(
                REBUILD, List.of(usedKey(activityId), inFlightKey(activityId), rebuildKey(activityId)), args.toArray());
        if (rebuilt != null && rebuilt == 1) {
            log.info(
                    "Stock counter of activity {} rebuilt: {} recorded, {} held",
                    activityId,
                    usage.recorded(),
                    usage.held().size());
        } else if (rebuilt != null && rebuilt == -1) {
            log.warn("Stock counter rebuild of activity {} discarded: its snapshot may be stale", activityId);
        }
    }

    @Override
    public void confirm(long activityId, TakeRef take) {
        try {
            redis.opsForZSet().remove(inFlightKey(activityId), member(take));
        } catch (RuntimeException e) {
            // The participation is recorded; reconciliation confirms the unit later.
            log.warn("Cannot confirm stock unit of take {} in activity {}", take.takeId(), activityId, e);
        }
    }

    @Override
    public void giveBack(long activityId, TakeRef take) {
        redis.execute(GIVE_BACK, List.of(usedKey(activityId), inFlightKey(activityId)), member(take));
    }

    @Override
    public List<TakeRef> inFlightSince(long activityId, Instant before) {
        Set<String> members = redis.opsForZSet().rangeByScore(inFlightKey(activityId), 0, before.toEpochMilli());
        return members == null
                ? List.of()
                : members.stream().map(RedisActivityStock::takeRef).toList();
    }

    private long runTake(Activity activity, TakeRef take) {
        Long result = redis.execute(
                TAKE,
                List.of(usedKey(activity.activityId()), inFlightKey(activity.activityId())),
                String.valueOf(activity.stockCount()),
                member(take),
                String.valueOf(clock.millis()),
                String.valueOf(ttl(activity).toSeconds()));
        return result == null ? MISSING : result;
    }

    /** Kept until one day after the activity ends, then Redis drops it. */
    private Duration ttl(Activity activity) {
        Duration untilEnd = Duration.between(LocalDateTime.now(clock), activity.endTime());
        return untilEnd.plusDays(1).compareTo(Duration.ofMinutes(1)) < 0 ? Duration.ofMinutes(1) : untilEnd.plusDays(1);
    }

    /** {@code takeId:userId}; the take id has no colon, the user id may. */
    static String member(TakeRef take) {
        return take.takeId() + ":" + take.userId();
    }

    static TakeRef takeRef(String member) {
        int colon = member.indexOf(':');
        return new TakeRef(member.substring(colon + 1), Long.parseLong(member.substring(0, colon)));
    }

    static String usedKey(long activityId) {
        return "lottery:activity:" + activityId + ":stock-used";
    }

    static String inFlightKey(long activityId) {
        return "lottery:activity:" + activityId + ":stock-in-flight";
    }

    static String rebuildKey(long activityId) {
        return "lottery:activity:" + activityId + ":stock-rebuild";
    }
}
