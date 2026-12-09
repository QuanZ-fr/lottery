package com.lottery.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lottery.application.draw.DrawService;
import com.lottery.application.jobs.DrawReservationRecoveryJob;
import com.lottery.application.messaging.EventSerializer;
import com.lottery.application.messaging.InvoiceListener;
import com.lottery.application.messaging.LotteryEventPublisher;
import com.lottery.application.metrics.LotteryMetrics;
import com.lottery.domain.activity.ActivityParticipation;
import com.lottery.domain.activity.NewTake;
import com.lottery.domain.activity.Participation;
import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardDelivery;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryResult;
import com.lottery.domain.award.GrantState;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.award.InvoiceState;
import com.lottery.domain.award.OrderView;
import com.lottery.domain.award.PrizeFulfillment;
import com.lottery.domain.award.UndeliveredInvoices;
import com.lottery.domain.award.WinningOrder;
import com.lottery.domain.rule.RuleEngine;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.strategy.DrawReservation;
import com.lottery.domain.strategy.DrawReservationRepository.Outcome;
import com.lottery.domain.strategy.GrantType;
import com.lottery.domain.strategy.PrizeDraw;
import com.lottery.domain.strategy.Strategy;
import com.lottery.domain.strategy.StrategyMode;
import com.lottery.domain.strategy.StrategyRepository;
import com.lottery.infrastructure.persistence.MyBatisDrawReservationRepository;
import com.lottery.infrastructure.persistence.MyBatisOrderRepository;
import com.lottery.infrastructure.persistence.MyBatisParticipationRepository;
import com.lottery.infrastructure.persistence.mapper.DrawReservationMapper;
import com.lottery.infrastructure.persistence.mapper.OrderMapper;
import com.lottery.infrastructure.persistence.mapper.ParticipationMapper;
import com.lottery.infrastructure.persistence.mapper.StrategyMapper;
import com.lottery.infrastructure.sharding.HashShardRouter;
import com.lottery.infrastructure.sharding.ShardRoutingDataSource;
import com.lottery.infrastructure.sharding.ShardTableInterceptor;
import com.lottery.infrastructure.sharding.ShardTransactions;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.ibatis.session.Configuration;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Failure cases of the draw across the main database and a user shard, with the real MyBatis mappers, shard
 * routing and transactions on two in-memory databases.
 */
class DrawReliabilityTest {

    private static final String USER = "member-7";
    private static final long STRATEGY = 10L;
    private static final long ACTIVITY = 20L;
    private static final String AWARD = "coupon";
    private static final Strategy STRATEGY_CONFIG =
            new Strategy(STRATEGY, "", StrategyMode.SINGLE, GrantType.IMMEDIATE, null, List.of());
    private static final Award COUPON = new Award(AWARD, AwardType.COUPON, "Coupon", "5 EUR");

    private EmbeddedDatabase mainDatabase;
    private EmbeddedDatabase userDatabase;
    private JdbcTemplate mainDb;
    private JdbcTemplate userDb;
    private MyBatisDrawReservationRepository reservations;
    private MyBatisOrderRepository orders;
    private MyBatisParticipationRepository participations;

    @BeforeEach
    void twoDatabasesWithTheRealMappers() throws Exception {
        mainDatabase = database();
        userDatabase = database();
        mainDb = new JdbcTemplate(mainDatabase);
        userDb = new JdbcTemplate(userDatabase);

        new ResourceDatabasePopulator(new ClassPathResource("db/migration/main/V2__draw_reservation.sql"))
                .execute(mainDatabase);
        mainDb.execute("CREATE TABLE strategy_detail (strategy_id BIGINT, award_id VARCHAR(64), "
                + "award_surplus_count INT, PRIMARY KEY (strategy_id, award_id))");
        mainDb.update("INSERT INTO strategy_detail VALUES (?, ?, ?)", STRATEGY, AWARD, 2);

        new ResourceDatabasePopulator(
                        new ClassPathResource("db/migration/shard/V5__participation_stock_guard.sql"),
                        new ClassPathResource("db/migration/shard/V6__participation_stock_hold.sql"),
                        new ClassPathResource("db/migration/shard/V9__stale_hold_time.sql"))
                .execute(userDatabase);
        userDb.execute(
                "CREATE TABLE user_take_activity (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id VARCHAR(64), "
                        + "take_id BIGINT, activity_id BIGINT, activity_name VARCHAR(64), take_date TIMESTAMP, take_count INT, "
                        + "strategy_id BIGINT, state INT, uuid VARCHAR(128) UNIQUE, request_key VARCHAR(64), update_time TIMESTAMP, UNIQUE (user_id, request_key))");
        userDb.execute(
                "CREATE TABLE user_take_activity_count (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id VARCHAR(64), "
                        + "activity_id BIGINT, total_count INT, left_count INT, update_time TIMESTAMP, UNIQUE (user_id, activity_id))");
        userDb.execute("CREATE TABLE user_strategy_export_000 (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                + "user_id VARCHAR(64), activity_id BIGINT, order_id BIGINT, strategy_id BIGINT, "
                + "strategy_mode INT, grant_type INT, grant_date TIMESTAMP, grant_state INT, "
                + "award_id VARCHAR(64), award_type INT, award_name VARCHAR(64), award_content VARCHAR(64), "
                + "uuid VARCHAR(64) UNIQUE, mq_state INT, create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                + "update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP, delivery_resends INT NOT NULL DEFAULT 0, "
                + "UNIQUE (user_id, order_id))");

        ShardRoutingDataSource routing = new ShardRoutingDataSource(mainDatabase, List.of(userDatabase));
        DataSourceTransactionManager transactions = new DataSourceTransactionManager(routing);
        SqlSessionTemplate mybatis = mybatis(routing);
        ShardTransactions shards = new ShardTransactions(new HashShardRouter(1, 1), transactions);

        reservations = new MyBatisDrawReservationRepository(
                mybatis.getMapper(DrawReservationMapper.class),
                mybatis.getMapper(StrategyMapper.class),
                new TransactionTemplate(transactions));
        orders = new MyBatisOrderRepository(
                mybatis.getMapper(OrderMapper.class),
                mybatis.getMapper(ParticipationMapper.class),
                shards,
                Clock.systemUTC());
        participations = new MyBatisParticipationRepository(mybatis.getMapper(ParticipationMapper.class), shards);
    }

    @AfterEach
    void closeDatabases() {
        mainDatabase.shutdown();
        userDatabase.shutdown();
    }

    @Test
    void sameTakeReservesStockOnlyOnceEvenWhenRequestedConcurrently() throws Exception {
        AtomicInteger selections = new AtomicInteger();
        Callable<Long> request = () -> reservations
                .reserve(7, USER, STRATEGY, soldOut -> {
                    selections.incrementAndGet();
                    return Optional.of(AWARD);
                })
                .id();

        Long first = concurrently(request, request);
        assertThat(reservationFor(7).id()).isEqualTo(first);
        assertThat(selections).hasValue(1);
        assertThat(stock()).isEqualTo(1);
    }

    @Test
    void anAwardThatRanOutBeforeItsStockWasTakenIsDrawnAgain() {
        mainDb.update("UPDATE strategy_detail SET award_surplus_count = 0");
        mainDb.update("INSERT INTO strategy_detail VALUES (?, ?, ?)", STRATEGY, "voucher", 1);
        List<Set<String>> calls = new java.util.ArrayList<>();

        DrawReservation reservation = reservations.reserve(7, USER, STRATEGY, soldOut -> {
            calls.add(soldOut);
            return Optional.of(soldOut.contains(AWARD) ? "voucher" : AWARD);
        });

        assertThat(reservation.awardId()).isEqualTo("voucher");
        assertThat(calls).containsExactly(Set.of(), Set.of(AWARD));
        assertThat(mainDb.queryForObject(
                        "SELECT award_surplus_count FROM strategy_detail WHERE award_id = 'voucher'", Integer.class))
                .isZero();
    }

    @Test
    void twoDifferentTakesCompeteForTheLastPrize() throws Exception {
        mainDb.update("UPDATE strategy_detail SET award_surplus_count = 1");
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<DrawReservation> left = workers.submit(() -> {
                start.await();
                return reservationFor(7);
            });
            Future<DrawReservation> right = workers.submit(() -> {
                start.await();
                return reservationFor(8);
            });
            start.countDown();
            assertThat(left.get(10, TimeUnit.SECONDS).won())
                    .isNotEqualTo(right.get(10, TimeUnit.SECONDS).won());
            assertThat(stock()).isZero();
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void drawRestoresStockAndPublishesNothingWhenTheShardRejectsTheOrder() {
        ActivityParticipation participation = mock(ActivityParticipation.class);
        when(participation.join(USER, ACTIVITY, null)).thenReturn(new Participation.Resumed(7L, STRATEGY));
        PrizeDraw prizeDraw = mock(PrizeDraw.class);
        when(prizeDraw.selectAward(STRATEGY, Set.of())).thenReturn(Optional.of(AWARD));
        when(prizeDraw.strategy(STRATEGY)).thenReturn(STRATEGY_CONFIG);
        StrategyRepository strategies = mock(StrategyRepository.class);
        when(strategies.findAward(AWARD)).thenReturn(Optional.of(COUPON));
        LotteryEventPublisher events = mock(LotteryEventPublisher.class);
        DrawService service = new DrawService(
                participation,
                participations,
                prizeDraw,
                strategies,
                reservations,
                orders,
                mock(RuleEngine.class),
                () -> 100L,
                events,
                new LotteryMetrics(new SimpleMeterRegistry()),
                Clock.systemUTC());

        // No participation row in the shard, so recording the order fails in the real shard transaction.
        assertThatThrownBy(() -> service.draw(USER, ACTIVITY, null))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONCURRENT_REQUEST));
        assertThat(stock()).isEqualTo(2);
        verifyNoInteractions(events);
    }

    @Test
    void knownOrderFailureRestoresStockAndASecondSettlementCannotRestoreItAgain() {
        DrawReservation reserved = reservationFor(7);
        assertThat(reservations.settle(
                        reserved.id(), locked -> recordOrder(7, 100) ? Outcome.RECORDED : Outcome.RELEASED))
                .isEqualTo(Outcome.RELEASED);
        assertThat(stock()).isEqualTo(2);
        assertThat(reservations.settle(reserved.id(), locked -> fail("A released reservation must not save an order")))
                .isEqualTo(Outcome.EXPIRED);
        assertThat(stock()).isEqualTo(2);
    }

    @Test
    void crashAfterTheShardCommitConfirmsTheReservationWithoutRestoringStock() {
        insertTake(7);
        DrawReservation reserved = reservationFor(7);

        assertThatThrownBy(() -> reservations.settle(reserved.id(), locked -> {
                    assertThat(recordOrder(7, 100)).isTrue();
                    throw new IllegalStateException("Simulated outage before the reservation commit");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(orders.hasRecordedDraw(USER, 7L)).isTrue();

        runRecovery(reserved.id());
        assertThat(reservationFor(7).state()).isEqualTo(DrawReservation.State.CONFIRMED);
        assertThat(stock()).isEqualTo(1);
    }

    @Test
    void expiredReservationWithoutOrderRestoresStockOnce() {
        DrawReservation reserved = reservationFor(7);
        runRecovery(reserved.id());
        runRecovery(reserved.id());
        assertThat(stock()).isEqualTo(2);
    }

    @Test
    void exhaustedInventoryKeepsTheNonWinningDecision() {
        mainDb.update("UPDATE strategy_detail SET award_surplus_count = 0");
        DrawReservation reserved = reservationFor(7);
        assertThat(reserved.won()).isFalse();
        assertThat(stock()).isZero();
        assertThat(reservationFor(7).id()).isEqualTo(reserved.id());
    }

    @Test
    void sameParticipationNumberCannotBeRecordedTwice() {
        NewTake take = new NewTake(7L, USER, ACTIVITY, "Draw", STRATEGY, 1, 3, LocalDateTime.now(), null);
        participations.record(take);

        assertThatThrownBy(() -> participations.record(
                        new NewTake(8L, USER, ACTIVITY, "Draw", STRATEGY, 1, 3, LocalDateTime.now(), null)))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONCURRENT_REQUEST));
        assertThat(participations.participationsLeft(USER, ACTIVITY)).hasValue(2);
        assertThat(participations.findUnfinished(USER, ACTIVITY)).contains(new Participation.Resumed(7L, STRATEGY));
    }

    @Test
    void duplicateKafkaDeliveryDeliversOnceAndAcknowledgesBoth() throws Exception {
        insertTake(7);
        assertThat(recordOrder(7, 100)).isTrue();
        PrizeFulfillment provider = mock(PrizeFulfillment.class);
        InvoiceListener listener = new InvoiceListener(
                orders,
                new AwardDelivery(provider),
                new EventSerializer(JsonMapper.builder().build()),
                new LotteryMetrics(new SimpleMeterRegistry()));
        Acknowledgment firstAck = mock(Acknowledgment.class);
        Acknowledgment secondAck = mock(Acknowledgment.class);
        ConsumerRecord<String, String> invoice = new ConsumerRecord<>(
                "lottery.invoices",
                0,
                0,
                "100",
                "{\"orderId\":100,\"userId\":\"member-7\",\"awardId\":\"coupon\",\"awardType\":\"COUPON\"}");

        concurrently(
                () -> {
                    listener.onInvoice(invoice, firstAck);
                    return true;
                },
                () -> {
                    listener.onInvoice(invoice, secondAck);
                    return true;
                });
        verify(provider, times(1)).deliver(any(), argThat(request -> request.orderId() == 100L));
        verify(firstAck).acknowledge();
        verify(secondAck).acknowledge();
        assertThat(grantState()).isEqualTo(1);
    }

    @Test
    void failedDeliveryStaysRetryable() {
        insertTake(7);
        assertThat(recordOrder(7, 100)).isTrue();

        assertThatThrownBy(() -> orders.deliverOnce(USER, 100L, AWARD, (type, request) -> {
                    throw new IllegalStateException("Provider unavailable");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(grantState()).isZero();
        orders.deliverOnce(
                USER, 100L, AWARD, (type, request) -> assertThat(type).isEqualTo(AwardType.COUPON));
        assertThat(grantState()).isEqualTo(1);
    }

    @Test
    void pendingInvoiceIsRetriedAndALateFailureCannotUndoThePublishedState() {
        insertTake(7);
        assertThat(recordOrder(7, 100)).isTrue();
        userDb.update("UPDATE user_strategy_export_000 SET create_time = TIMESTAMPADD(MINUTE, -6, CURRENT_TIMESTAMP)");
        assertThat(orders.pendingInvoices()).singleElement().satisfies(invoice -> {
            assertThat(invoice.orderId()).isEqualTo(100L);
            assertThat(invoice.awardType()).isEqualTo(AwardType.COUPON);
        });

        orders.markInvoice(USER, 100L, InvoiceState.PUBLISHED);
        orders.markInvoice(USER, 100L, InvoiceState.FAILED);
        assertThat(userDb.queryForObject("SELECT mq_state FROM user_strategy_export_000", Integer.class))
                .isEqualTo(1);
        assertThat(orders.pendingInvoices()).isEmpty();
    }

    @Test
    void staleUndeliveredInvoiceIsClaimedOnceWhileDeliveredOrdersAreSkipped() {
        insertTake(7);
        insertTake(8);
        assertThat(recordOrder(7, 100)).isTrue();
        assertThat(recordOrder(8, 101)).isTrue();
        userDb.update("""
                UPDATE user_strategy_export_000
                SET mq_state = 1, update_time = TIMESTAMPADD(MINUTE, -31, CURRENT_TIMESTAMP)
                """);
        userDb.update("UPDATE user_strategy_export_000 SET grant_state = 1 WHERE order_id = 101");

        assertThat(orders.claimUndeliveredInvoices(5).toResend())
                .extracting(Invoice::orderId)
                .containsExactly(100L);
        assertThat(orders.claimUndeliveredInvoices(5).toResend()).isEmpty();
    }

    @Test
    void orderStillUndeliveredAfterItsResendsIsHeldUntilAnOperatorReleasesIt() {
        insertTake(7);
        assertThat(recordOrder(7, 100)).isTrue();
        PrizeFulfillment provider = mock(PrizeFulfillment.class);
        AwardDelivery delivery = new AwardDelivery(provider);

        for (int resend = 0; resend < 2; resend++) {
            publishedLongAgo();
            assertThat(orders.claimUndeliveredInvoices(2).toResend())
                    .extracting(Invoice::orderId)
                    .containsExactly(100L);
            // Only resends that Kafka acknowledged count: a claim alone does not use one up.
            publishedLongAgo();
            assertThat(orders.claimUndeliveredInvoices(2).held()).isEmpty();
            orders.countResend(USER, 100);
        }
        publishedLongAgo();
        UndeliveredInvoices givenUp = orders.claimUndeliveredInvoices(2);
        assertThat(givenUp.toResend()).isEmpty();
        assertThat(givenUp.held()).extracting(Invoice::orderId).containsExactly(100L);
        assertThat(grantState()).isEqualTo(GrantState.HELD.code());

        // Held: no automatic resend, and a late message delivers nothing.
        publishedLongAgo();
        assertThat(orders.claimUndeliveredInvoices(2).held()).isEmpty();
        assertThat(orders.heldOrders(0, 10)).extracting(OrderView::orderId).containsExactly(100L);
        assertThat(orders.deliverOnce(USER, 100, AWARD, delivery::deliver).status())
                .isEqualTo(DeliveryResult.Status.NOT_DUE);
        verifyNoInteractions(provider);

        assertThat(orders.releaseHeld(USER, 100)).map(Invoice::orderId).contains(100L);
        assertThat(orders.releaseHeld(USER, 100)).isEmpty();
        assertThat(orders.heldOrders(0, 10)).isEmpty();
        assertThat(userDb.queryForObject("SELECT delivery_resends FROM user_strategy_export_000", Integer.class))
                .isZero();
        assertThat(orders.deliverOnce(USER, 100, AWARD, delivery::deliver).status())
                .isEqualTo(DeliveryResult.Status.DELIVERED);
    }

    @Test
    void scheduledAndManualPrizesAreNotSentBeforeTheyAreDue() {
        insertTake(7);
        insertTake(8);
        LocalDateTime tomorrow = LocalDateTime.now(ZoneOffset.UTC).plusDays(1);
        assertThat(orders.recordWin(
                        new WinningOrder(100, USER, ACTIVITY, 7, granted(GrantType.SCHEDULED, tomorrow), COUPON)))
                .isTrue();
        assertThat(orders.recordWin(new WinningOrder(101, USER, ACTIVITY, 8, granted(GrantType.MANUAL, null), COUPON)))
                .isTrue();
        userDb.update("UPDATE user_strategy_export_000 SET create_time = TIMESTAMPADD(MINUTE, -6, CURRENT_TIMESTAMP)");

        assertThat(orders.pendingInvoices()).isEmpty();
        assertThat(orders.heldOrders(0, 10)).extracting(OrderView::orderId).containsExactly(101L);
        assertThat(orders.heldOrders(101, 10)).isEmpty();
        assertThat(orders.findOrder(USER, 101)).map(OrderView::grantState).contains(GrantState.HELD);
        PrizeFulfillment provider = mock(PrizeFulfillment.class);
        assertThat(orders.deliverOnce(USER, 100, AWARD, new AwardDelivery(provider)::deliver)
                        .status())
                .isEqualTo(DeliveryResult.Status.NOT_DUE);
        verifyNoInteractions(provider);

        userDb.update("UPDATE user_strategy_export_000 SET grant_date = ? WHERE order_id = 100", tomorrow.minusDays(2));
        assertThat(orders.pendingInvoices()).extracting(Invoice::orderId).containsExactly(100L);
    }

    @Test
    void ordersWithAMissingOrUnknownAwardTypeAreHeldWithoutStoppingTheOthers() {
        insertTake(7);
        insertTake(8);
        insertTake(9);
        assertThat(recordOrder(7, 100)).isTrue();
        assertThat(recordOrder(8, 101)).isTrue();
        assertThat(recordOrder(9, 102)).isTrue();
        userDb.update("UPDATE user_strategy_export_000 SET award_type = 99 WHERE order_id = 100");
        userDb.update("UPDATE user_strategy_export_000 SET award_type = NULL WHERE order_id = 102");
        userDb.update("UPDATE user_strategy_export_000 SET create_time = TIMESTAMPADD(MINUTE, -6, CURRENT_TIMESTAMP)");

        assertThat(orders.pendingInvoices()).extracting(Invoice::orderId).containsExactly(101L);
        assertThat(orders.heldOrders(0, 10))
                .extracting(OrderView::awardType)
                .containsExactly("UNKNOWN(99)", "UNKNOWN(null)");
        assertThatThrownBy(() -> orders.releaseHeld(USER, 100))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_ORDER));
    }

    @Test
    void aLateKafkaAcknowledgementGivesTheConsumerTheFullDelayAgain() {
        insertTake(7);
        assertThat(recordOrder(7, 100)).isTrue();
        publishedLongAgo();
        assertThat(orders.claimUndeliveredInvoices(1).toResend()).hasSize(1);

        // The resend waited in the send queue for over 30 minutes before Kafka acknowledged it.
        userDb.update("UPDATE user_strategy_export_000 SET update_time = TIMESTAMPADD(MINUTE, -31, CURRENT_TIMESTAMP)");
        orders.countResend(USER, 100);

        UndeliveredInvoices next = orders.claimUndeliveredInvoices(1);
        assertThat(next.toResend()).isEmpty();
        assertThat(next.held()).isEmpty();
    }

    private static Strategy granted(GrantType grantType, LocalDateTime grantDate) {
        return new Strategy(STRATEGY, "", StrategyMode.SINGLE, grantType, grantDate, List.of());
    }

    private void publishedLongAgo() {
        userDb.update("""
                UPDATE user_strategy_export_000
                SET mq_state = 1, update_time = TIMESTAMPADD(MINUTE, -31, CURRENT_TIMESTAMP)
                """);
    }

    private static EmbeddedDatabase database() {
        return new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("lottery-" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE")
                .build();
    }

    private static SqlSessionTemplate mybatis(ShardRoutingDataSource dataSource) throws Exception {
        Configuration configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setArgNameBasedConstructorAutoMapping(true);
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        factory.setConfiguration(configuration);
        factory.setPlugins(new ShardTableInterceptor());
        factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources("classpath*:mybatis/*.xml"));
        return new SqlSessionTemplate(factory.getObject());
    }

    private DrawReservation reservationFor(long takeId) {
        return reservations.reserve(takeId, USER, STRATEGY, soldOut -> Optional.of(AWARD));
    }

    private void insertTake(long takeId) {
        userDb.update(
                "INSERT INTO user_take_activity (take_id, user_id, activity_id, state) VALUES (?, ?, ?, 0)",
                takeId,
                USER,
                ACTIVITY);
    }

    private boolean recordOrder(long takeId, long orderId) {
        return orders.recordWin(new WinningOrder(orderId, USER, ACTIVITY, takeId, STRATEGY_CONFIG, COUPON));
    }

    private void runRecovery(long reservationId) {
        mainDb.update(
                "UPDATE draw_reservation SET created_at = TIMESTAMPADD(MINUTE, -6, CURRENT_TIMESTAMP) WHERE id = ?",
                reservationId);
        new DrawReservationRecoveryJob(reservations, orders).recoverExpiredReservations();
    }

    private int stock() {
        return mainDb.queryForObject("SELECT award_surplus_count FROM strategy_detail", Integer.class);
    }

    private int grantState() {
        return userDb.queryForObject("SELECT grant_state FROM user_strategy_export_000", Integer.class);
    }

    private static <T> T concurrently(Callable<T> first, Callable<T> second) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<T> left = workers.submit(() -> {
                start.await();
                return first.call();
            });
            Future<T> right = workers.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();
            T result = left.get(10, TimeUnit.SECONDS);
            assertThat(right.get(10, TimeUnit.SECONDS)).isEqualTo(result);
            return result;
        } finally {
            workers.shutdownNow();
        }
    }
}
