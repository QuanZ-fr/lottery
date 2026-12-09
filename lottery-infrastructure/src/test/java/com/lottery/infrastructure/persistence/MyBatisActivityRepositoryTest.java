package com.lottery.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivitySearch;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.NewActivity;
import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.strategy.GrantType;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyAward;
import com.lottery.domain.strategy.StrategyMode;
import com.lottery.infrastructure.persistence.mapper.ActivityMapper;
import com.lottery.infrastructure.persistence.mapper.StrategyMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;

/** Runs the real mapper XML against H2 in MySQL mode. */
class MyBatisActivityRepositoryTest {

    private static final LocalDateTime BEGIN = LocalDateTime.of(2027, 1, 1, 0, 0);

    private EmbeddedDatabase database;
    private JdbcTemplate jdbc;
    private MyBatisActivityRepository activities;
    private MyBatisStrategyRepository strategies;

    @BeforeEach
    void setUp() throws Exception {
        database = H2Databases.create();
        jdbc = new JdbcTemplate(database);
        jdbc.execute("CREATE TABLE activity (id BIGINT AUTO_INCREMENT PRIMARY KEY, activity_id BIGINT UNIQUE,"
                + " activity_name VARCHAR(64), activity_desc VARCHAR(128), begin_date_time TIMESTAMP,"
                + " end_date_time TIMESTAMP, stock_count INT, stock_surplus_count INT, take_count INT,"
                + " strategy_id BIGINT, state INT, creator VARCHAR(64), update_time TIMESTAMP)");
        jdbc.execute("CREATE TABLE award (id BIGINT AUTO_INCREMENT PRIMARY KEY, award_id VARCHAR(64) UNIQUE,"
                + " award_type INT, award_name VARCHAR(64), award_content VARCHAR(128))");
        jdbc.execute("CREATE TABLE strategy (id BIGINT AUTO_INCREMENT PRIMARY KEY, strategy_id BIGINT UNIQUE,"
                + " strategy_desc VARCHAR(128), strategy_mode INT, grant_type INT, grant_date TIMESTAMP)");
        jdbc.execute("CREATE TABLE strategy_detail (id BIGINT AUTO_INCREMENT PRIMARY KEY, strategy_id BIGINT,"
                + " award_id VARCHAR(64), award_name VARCHAR(128), award_count INT, award_surplus_count INT,"
                + " award_rate DECIMAL(7, 6))");
        SqlSessionTemplate mybatis = H2Databases.mybatis(database);
        StrategyMapper strategyMapper = mybatis.getMapper(StrategyMapper.class);
        activities = new MyBatisActivityRepository(mybatis.getMapper(ActivityMapper.class), strategyMapper);
        strategies = new MyBatisStrategyRepository(strategyMapper);
    }

    @AfterEach
    void tearDown() {
        database.shutdown();
    }

    @Test
    void createdActivityCanBeReadBackWithItsStrategy() {
        activities.create(newActivity(101L, "Rewards", "Nora"));

        assertThat(activities.find(101L)).get().satisfies(activity -> {
            assertThat(activity.state()).isEqualTo(ActivityState.EDITING);
            assertThat(activity.stockSurplusCount()).isEqualTo(50);
        });
        Strategy strategy = strategies.find(1101L).orElseThrow();
        assertThat(strategy.mode()).isEqualTo(StrategyMode.SINGLE);
        assertThat(strategy.awards()).singleElement().satisfies(award -> assertThat(award.rate())
                .isEqualByComparingTo("0.000125"));
        assertThat(strategies.findAward("award-101"))
                .get()
                .extracting(Award::type)
                .isEqualTo(AwardType.COUPON);
    }

    @Test
    void duplicateIdsAreReportedAsABusinessError() {
        activities.create(newActivity(101L, "Rewards", "Nora"));

        assertThatThrownBy(() -> activities.create(newActivity(101L, "Rewards", "Nora")))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.DUPLICATE_ACTIVITY));
    }

    @Test
    void stateChangeIsACompareAndSet() {
        activities.create(newActivity(101L, "Rewards", "Nora"));

        assertThat(activities.changeState(101L, ActivityState.EDITING, ActivityState.SUBMITTED))
                .isTrue();
        assertThat(activities.changeState(101L, ActivityState.EDITING, ActivityState.SUBMITTED))
                .isFalse();
        assertThat(activities.find(101L)).get().extracting(Activity::state).isEqualTo(ActivityState.SUBMITTED);
    }

    @Test
    void searchCombinesFiltersAndPages() {
        activities.create(newActivity(101L, "Rewards", "Nora"));
        activities.create(newActivity(102L, "Rewards", "Nora"));
        activities.create(newActivity(103L, "Rewards", "Iris"));
        activities.create(newActivity(104L, "Other", "Nora"));

        var page = activities.search(new ActivitySearch(null, "Rewards", "Nora", 2, 1));
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(Activity::activityId).containsExactly(101L);
        assertThat(activities
                        .search(new ActivitySearch(103L, "Rewards", "Nora", 1, 20))
                        .total())
                .isZero();
    }

    @Test
    void storedStockOnlyGoesDown() {
        activities.create(newActivity(101L, "Rewards", "Nora"));

        activities.lowerStockSurplus(101L, 40);
        activities.lowerStockSurplus(101L, 45);
        assertThat(activities.find(101L))
                .get()
                .extracting(Activity::stockSurplusCount)
                .isEqualTo(40);
    }

    @Test
    void schedulerScanPagesThroughApprovedAndRunningActivities() {
        activities.create(newActivity(101L, "A", "Nora"));
        activities.create(newActivity(102L, "B", "Nora"));
        activities.create(newActivity(103L, "C", "Nora"));
        jdbc.update("UPDATE activity SET state = 4 WHERE activity_id IN (101, 103)");

        assertThat(activities.findScheduled(0, 1))
                .extracting(Activity::activityId)
                .containsExactly(101L);
        assertThat(activities.findScheduled(101, 10))
                .extracting(Activity::activityId)
                .containsExactly(103L);
    }

    private static NewActivity newActivity(long id, String name, String creator) {
        long strategyId = 1000 + id;
        Activity activity = new Activity(
                id, name, "", BEGIN, BEGIN.plusDays(30), 50, 50, 2, strategyId, ActivityState.EDITING, creator);
        Strategy strategy = new Strategy(
                strategyId,
                "",
                StrategyMode.SINGLE,
                GrantType.IMMEDIATE,
                null,
                List.of(new StrategyAward("award-" + id, "Coupon", 10, 10, new BigDecimal("0.000125"))));
        return new NewActivity(
                activity, strategy, List.of(new Award("award-" + id, AwardType.COUPON, "Coupon", "5 EUR")));
    }
}
