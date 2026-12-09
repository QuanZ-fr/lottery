package com.lottery.infrastructure.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.ActivityStock.Counter;
import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.StockUsage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class RedisActivityStockIT {

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4").withExposedPorts(6379);

    private static final long ACTIVITY = 1L;
    private static final TakeRef FIRST = new TakeRef("account:alice", 7);
    private static final TakeRef SECOND = new TakeRef("bob", 8);
    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final LocalDateTime UTC_NOW = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    private LettuceConnectionFactory factory;
    private StringRedisTemplate redis;
    private ParticipationRepository participations;
    private RedisActivityStock stock;

    @BeforeEach
    void connect() {
        factory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        redis.delete(List.of(
                RedisActivityStock.usedKey(ACTIVITY),
                RedisActivityStock.inFlightKey(ACTIVITY),
                RedisActivityStock.rebuildKey(ACTIVITY)));
        participations = mock(ParticipationRepository.class);
        when(participations.stockUsage(ACTIVITY)).thenReturn(new StockUsage(0, List.of()));
        stock = new RedisActivityStock(redis, participations, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void close() {
        factory.destroy();
    }

    @Test
    void takingOrReturningTheSamePendingUnitTwiceDoesNotChangeTheCountTwice() {
        Activity activity = activity(1);
        assertThat(stock.take(activity, FIRST)).hasValue(0);
        assertThat(stock.take(activity, FIRST)).hasValue(0);
        assertThat(stock.take(activity, SECOND)).isEmpty();
        assertThat(stock.inFlightSince(ACTIVITY, NOW.minusMillis(1))).isEmpty();
        assertThat(stock.inFlightSince(ACTIVITY, NOW)).containsExactly(FIRST);

        stock.giveBack(ACTIVITY, FIRST);
        stock.giveBack(ACTIVITY, FIRST);
        assertThat(stock.take(activity, SECOND)).hasValue(0);
        stock.confirm(ACTIVITY, SECOND);
        stock.giveBack(ACTIVITY, SECOND);

        assertThat(stock.inFlightSince(ACTIVITY, NOW)).isEmpty();
        assertThat(redis.opsForValue().get(RedisActivityStock.usedKey(ACTIVITY)))
                .isEqualTo("1");
    }

    @Test
    void rebuildStartsFromTheShardsAndDiscardsMarkersOfTheLostCounter() {
        Activity activity = activity(3);
        when(participations.stockUsage(ACTIVITY))
                .thenReturn(new StockUsage(1, List.of()))
                // FIRST recorded its participation meanwhile; SECOND holds a unit.
                .thenReturn(new StockUsage(2, List.of(SECOND)));
        assertThat(stock.take(activity, FIRST)).hasValue(1);

        redis.delete(RedisActivityStock.usedKey(ACTIVITY));
        assertThat(stock.take(activity, SECOND)).hasValue(0);
        stock.giveBack(ACTIVITY, FIRST);

        assertThat(redis.opsForValue().get(RedisActivityStock.usedKey(ACTIVITY)))
                .isEqualTo("3");
        assertThat(stock.inFlightSince(ACTIVITY, NOW)).containsExactly(SECOND);
    }

    @Test
    void aTakeInProgressWhenRedisLosesTheCounterStillCountsAfterTheRebuild() {
        Activity activity = activity(1);
        when(participations.stockUsage(ACTIVITY))
                .thenReturn(new StockUsage(0, List.of(FIRST)))
                // FIRST got the last unit but has not recorded it yet when Redis loses everything.
                .thenReturn(new StockUsage(0, List.of(FIRST, SECOND)));
        assertThat(stock.take(activity, FIRST)).hasValue(0);

        redis.delete(List.of(
                RedisActivityStock.usedKey(ACTIVITY),
                RedisActivityStock.inFlightKey(ACTIVITY),
                RedisActivityStock.rebuildKey(ACTIVITY)));
        assertThat(stock.take(activity, SECOND)).isEmpty();

        // Both are in flight: recovery confirms FIRST once recorded and gives SECOND's unit back.
        assertThat(stock.inFlightSince(ACTIVITY, NOW)).containsExactlyInAnyOrder(FIRST, SECOND);
        stock.giveBack(ACTIVITY, SECOND);
        assertThat(redis.opsForValue().get(RedisActivityStock.usedKey(ACTIVITY)))
                .isEqualTo("1");
    }

    @Test
    void aSlowRebuildCannotWriteASnapshotOlderThanASecondDataLoss() {
        Activity activity = activity(2);
        TakeRef third = new TakeRef("carol", 9);
        ParticipationRepository otherShardsView = mock(ParticipationRepository.class);
        RedisActivityStock otherInstance =
                new RedisActivityStock(redis, otherShardsView, Clock.fixed(NOW, ZoneOffset.UTC));
        when(otherShardsView.stockUsage(ACTIVITY)).thenReturn(new StockUsage(0, List.of(FIRST)));
        when(participations.stockUsage(ACTIVITY))
                .thenAnswer(slowSnapshot -> {
                    // While this instance reads its snapshot, another one rebuilds, FIRST records its
                    // participation, then Redis loses everything again.
                    assertThat(otherInstance.take(activity, FIRST)).hasValue(1);
                    otherInstance.confirm(ACTIVITY, FIRST);
                    redis.delete(List.of(
                            RedisActivityStock.usedKey(ACTIVITY),
                            RedisActivityStock.inFlightKey(ACTIVITY),
                            RedisActivityStock.rebuildKey(ACTIVITY)));
                    return new StockUsage(0, List.of(SECOND));
                })
                .thenReturn(new StockUsage(1, List.of(SECOND)));

        assertThat(stock.take(activity, SECOND)).hasValue(0);
        assertThat(stock.take(activity, third)).isEmpty();
        assertThat(redis.opsForValue().get(RedisActivityStock.usedKey(ACTIVITY)))
                .isEqualTo("2");
    }

    @Test
    void aUnitNoReplicaAcknowledgedIsGivenBackAndNotGranted() {
        Activity activity = activity(1);
        // This Redis has no replica, so WAIT never gets the acknowledgement it asks for.
        RedisActivityStock replicated = new RedisActivityStock(
                redis, participations, Clock.fixed(NOW, ZoneOffset.UTC), 1, Duration.ofMillis(20));

        assertThatThrownBy(() -> replicated.take(activity, FIRST)).isInstanceOf(IllegalStateException.class);
        assertThat(stock.counter(ACTIVITY)).contains(new Counter(0, 0));
        assertThat(stock.take(activity, SECOND)).hasValue(0);
    }

    @Test
    void theCounterShowsUnitsInFlightSoThatLostOnesCanBeSeen() {
        Activity activity = activity(1);
        assertThat(stock.take(activity, FIRST)).hasValue(0);
        assertThat(stock.counter(ACTIVITY)).contains(new Counter(1, 1));

        // Redis lost the pending set but kept the count: giving the unit back cannot work any more.
        redis.delete("lottery:activity:" + ACTIVITY + ":stock-in-flight");
        stock.giveBack(ACTIVITY, FIRST);
        assertThat(stock.counter(ACTIVITY)).contains(new Counter(1, 0));
    }

    @Test
    void aDiscardedCounterIsRebuiltByTheNextTake() {
        Activity activity = activity(2);
        assertThat(stock.take(activity, FIRST)).hasValue(1);
        when(participations.stockUsage(ACTIVITY)).thenReturn(new StockUsage(2, List.of()));

        stock.discardCounter(ACTIVITY);
        assertThat(stock.counter(ACTIVITY)).isEmpty();
        assertThat(stock.take(activity, SECOND)).isEmpty();
        assertThat(stock.counter(ACTIVITY)).contains(new Counter(2, 0));
    }

    private Activity activity(int totalStock) {
        return new Activity(
                ACTIVITY,
                "Draw",
                null,
                UTC_NOW.minusHours(1),
                UTC_NOW.plusHours(1),
                totalStock,
                0,
                1,
                10,
                ActivityState.RUNNING,
                "ops");
    }
}
