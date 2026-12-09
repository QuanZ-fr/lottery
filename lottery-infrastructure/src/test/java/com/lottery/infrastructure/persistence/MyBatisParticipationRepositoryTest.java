package com.lottery.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.NewTake;
import com.lottery.domain.activity.RecordedTake;
import com.lottery.domain.activity.StockUsage;
import com.lottery.domain.activity.TakeState;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.infrastructure.persistence.mapper.ParticipationMapper;
import com.lottery.infrastructure.sharding.HashShardRouter;
import com.lottery.infrastructure.sharding.ShardRoutingDataSource;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class MyBatisParticipationRepositoryTest {

    private static final long ACTIVITY = 10L;
    private static final long STRATEGY = 20L;
    private static final String FIRST_USER = "a";
    private static final String SECOND_USER = "d";
    private EmbeddedDatabase main;
    private EmbeddedDatabase first;
    private EmbeddedDatabase second;
    private MyBatisParticipationRepository participations;

    @BeforeEach
    void connectTwoShards() throws Exception {
        main = H2Databases.create();
        first = H2Databases.create();
        second = H2Databases.create();
        for (EmbeddedDatabase shard : List.of(first, second)) {
            new ResourceDatabasePopulator(
                            new ClassPathResource("db/migration/shard/V5__participation_stock_guard.sql"),
                            new ClassPathResource("db/migration/shard/V6__participation_stock_hold.sql"),
                            new ClassPathResource("db/migration/shard/V10__stale_hold_time.sql"))
                    .execute(shard);
            JdbcTemplate jdbc = new JdbcTemplate(shard);
            jdbc.execute("""
                    CREATE TABLE user_take_activity (
                      id BIGINT AUTO_INCREMENT PRIMARY KEY,
                      user_id VARCHAR(64), take_id BIGINT, activity_id BIGINT, activity_name VARCHAR(64),
                      take_date TIMESTAMP, take_count INT, strategy_id BIGINT, state INT,
                      uuid VARCHAR(128) UNIQUE, request_key VARCHAR(64), update_time TIMESTAMP,
                      UNIQUE (user_id, request_key)
                    )
                    """);
            jdbc.execute("""
                    CREATE TABLE user_take_activity_count (
                      user_id VARCHAR(64), activity_id BIGINT, total_count INT, left_count INT, update_time TIMESTAMP,
                      UNIQUE (user_id, activity_id)
                    )
                    """);
        }

        HashShardRouter router = new HashShardRouter(2, 4);
        assertThat(router.locate(FIRST_USER).database())
                .isNotEqualTo(router.locate(SECOND_USER).database());
        ShardRoutingDataSource routing = new ShardRoutingDataSource(main, List.of(first, second));
        ShardTransactions shards = new ShardTransactions(router, new DataSourceTransactionManager(routing));
        participations = new MyBatisParticipationRepository(
                H2Databases.mybatis(routing).getMapper(ParticipationMapper.class), shards);
    }

    @AfterEach
    void close() {
        second.shutdown();
        first.shutdown();
        main.shutdown();
    }

    @Test
    void keyIsPersistedAndReadsBackTheCommittedDrawState() {
        participations.record(take(1, FIRST_USER, ACTIVITY, 1, "same-key"));

        assertThat(participations.findByRequestKey(FIRST_USER, "same-key"))
                .contains(new RecordedTake(1, ACTIVITY, STRATEGY, TakeState.UNFINISHED));
        assertThat(participations.findUnfinished(FIRST_USER, ACTIVITY)).isEmpty();
        assertThat(participations.markDrawn(FIRST_USER, ACTIVITY, 1)).isTrue();
        assertThat(participations.takeState(FIRST_USER, 1)).contains(TakeState.DRAWN);
        assertThat(participations.findByRequestKey(FIRST_USER, "same-key"))
                .contains(new RecordedTake(1, ACTIVITY, STRATEGY, TakeState.DRAWN));
    }

    @Test
    void duplicateKeyRollsBackTheQuotaDebitAndCountsBothShardsExactlyOnce() {
        participations.record(take(1, FIRST_USER, ACTIVITY, 1, "same-key"));
        participations.record(take(2, SECOND_USER, ACTIVITY, 1, "same-key"));

        assertThatThrownBy(() -> participations.record(take(3, FIRST_USER, ACTIVITY, 2, "same-key")))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONCURRENT_REQUEST));
        assertThat(participations.participationsLeft(FIRST_USER, ACTIVITY)).hasValue(2);
        assertThat(participations.countTakes(ACTIVITY)).isEqualTo(2);
        assertThat(participations.takeState(FIRST_USER, 3)).isEmpty();
    }

    @Test
    void recoveryClosesMissingTakesBeforeReturningStock() {
        assertThat(participations.settleExpiredStock(FIRST_USER, 7)).isFalse();

        assertThatThrownBy(() -> participations.record(take(7, FIRST_USER, ACTIVITY, 1, "late")))
                .isInstanceOfSatisfying(LotteryException.class, failure -> assertThat(failure.code())
                        .isEqualTo(ErrorCode.CONCURRENT_REQUEST));
        assertThat(participations.participationsLeft(FIRST_USER, ACTIVITY)).isEmpty();
        assertThat(participations.settleExpiredStock(FIRST_USER, 7)).isFalse();

        participations.record(take(8, FIRST_USER, ACTIVITY, 1, "late"));
        assertThat(participations.settleExpiredStock(FIRST_USER, 8)).isTrue();
        assertThat(participations.countTakes(ACTIVITY)).isEqualTo(1);
    }

    @Test
    void stockUsageCountsHeldTakesUntilTheyAreRecordedOrDropped() {
        participations.record(take(1, FIRST_USER, ACTIVITY, 1, null));
        participations.holdStock(FIRST_USER, ACTIVITY, 2);
        participations.holdStock(SECOND_USER, ACTIVITY, 3);
        participations.holdStock(SECOND_USER, ACTIVITY + 1, 4);

        assertThat(participations.stockUsage(ACTIVITY).recorded()).isEqualTo(1);
        assertThat(participations.stockUsage(ACTIVITY).held())
                .containsExactlyInAnyOrder(new TakeRef(FIRST_USER, 2), new TakeRef(SECOND_USER, 3));

        // Recording deletes the hold in the same transaction; a sold-out take drops it.
        participations.record(take(2, FIRST_USER, ACTIVITY, 2, null));
        participations.dropStockHold(SECOND_USER, 3);
        assertThat(participations.stockUsage(ACTIVITY)).isEqualTo(new StockUsage(2, List.of()));

        // A hold that recovery released is not a held unit any more, and is kept to stop a late writer.
        participations.holdStock(FIRST_USER, ACTIVITY, 5);
        assertThat(participations.settleExpiredStock(FIRST_USER, 5)).isFalse();
        participations.dropStockHold(FIRST_USER, 5);
        assertThat(participations.stockUsage(ACTIVITY).used()).isEqualTo(2);
        assertThatThrownBy(() -> participations.record(take(5, FIRST_USER, ACTIVITY, 3, null)))
                .isInstanceOf(LotteryException.class);
    }

    @Test
    void staleHoldsAreTheOpenOnesOlderThanTheThreshold() {
        participations.holdStock(FIRST_USER, ACTIVITY, 1);
        participations.holdStock(SECOND_USER, ACTIVITY, 2);
        participations.holdStock(SECOND_USER, ACTIVITY, 3);
        assertThat(participations.settleExpiredStock(SECOND_USER, 3)).isFalse();
        assertThat(participations.staleHolds(ACTIVITY, Duration.ofMinutes(10))).isEmpty();

        for (EmbeddedDatabase shard : List.of(first, second)) {
            new JdbcTemplate(shard)
                    .update(
                            "UPDATE participation_stock_guard SET create_time = TIMESTAMPADD(MINUTE, -11, CURRENT_TIMESTAMP(3))");
        }
        assertThat(participations.staleHolds(ACTIVITY, Duration.ofMinutes(10)))
                .containsExactlyInAnyOrder(new TakeRef(FIRST_USER, 1), new TakeRef(SECOND_USER, 2));
    }

    private NewTake take(long takeId, String user, long activityId, int sequence, String requestKey) {
        return new NewTake(
                takeId,
                user,
                activityId,
                "Draw",
                STRATEGY,
                sequence,
                3,
                LocalDateTime.of(2027, 1, 1, 10, 0),
                requestKey);
    }
}
