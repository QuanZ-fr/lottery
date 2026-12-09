package cn.itedus.lottery.test;

import cn.bugstack.middleware.db.router.DBRouterConfig;
import cn.bugstack.middleware.db.router.dynamic.DynamicDataSource;
import cn.bugstack.middleware.db.router.dynamic.DynamicMybatisPlugin;
import cn.bugstack.middleware.db.router.strategy.IDBRouterStrategy;
import cn.bugstack.middleware.db.router.strategy.impl.DBRouterStrategyHashCode;
import cn.itedus.lottery.application.mq.consumer.LotteryInvoiceListener;
import cn.itedus.lottery.application.mq.producer.InvoicePublisher;
import cn.itedus.lottery.application.process.draw.impl.ActivityDrawProcessImpl;
import cn.itedus.lottery.application.process.draw.req.DrawProcessReq;
import cn.itedus.lottery.application.process.draw.res.DrawProcessResult;
import cn.itedus.lottery.application.worker.DrawReservationRecovery;
import cn.itedus.lottery.common.Constants;
import cn.itedus.lottery.domain.activity.model.res.PartakeResult;
import cn.itedus.lottery.domain.activity.model.vo.DrawOrderVO;
import cn.itedus.lottery.domain.activity.service.partake.IActivityPartake;
import cn.itedus.lottery.domain.activity.service.partake.impl.ActivityPartakeImpl;
import cn.itedus.lottery.domain.award.model.res.DistributionRes;
import cn.itedus.lottery.domain.award.repository.IOrderRepository;
import cn.itedus.lottery.domain.award.service.factory.DistributionGoodsFactory;
import cn.itedus.lottery.domain.award.service.goods.IDistributionGoods;
import cn.itedus.lottery.domain.strategy.model.res.DrawResult;
import cn.itedus.lottery.domain.strategy.model.vo.DrawAwardVO;
import cn.itedus.lottery.domain.strategy.model.vo.DrawReservation;
import cn.itedus.lottery.domain.strategy.repository.IDrawReservationRepository;
import cn.itedus.lottery.domain.strategy.repository.IDrawReservationRepository.Outcome;
import cn.itedus.lottery.domain.strategy.service.draw.IDrawExec;
import cn.itedus.lottery.domain.support.ids.IIdGenerator;
import cn.itedus.lottery.infrastructure.dao.IDrawReservationDao;
import cn.itedus.lottery.infrastructure.dao.IStrategyDetailDao;
import cn.itedus.lottery.infrastructure.dao.IUserStrategyExportDao;
import cn.itedus.lottery.infrastructure.dao.IUserTakeActivityDao;
import cn.itedus.lottery.infrastructure.po.UserStrategyExport;
import cn.itedus.lottery.infrastructure.repository.DrawReservationRepository;
import cn.itedus.lottery.infrastructure.repository.OrderRepository;
import cn.itedus.lottery.infrastructure.repository.StrategyRepository;
import cn.itedus.lottery.infrastructure.repository.UserTakeActivityRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DrawReliabilityTest {

    private static final String USER = "member-7";
    private static final long STRATEGY = 10L;
    private static final long ACTIVITY = 20L;
    private static final String AWARD = "coupon";

    private EmbeddedDatabase defaultDatabase;
    private EmbeddedDatabase userDatabase;
    private JdbcTemplate stockDb;
    private JdbcTemplate userDb;
    private IDBRouterStrategy router;
    private IUserStrategyExportDao orderMapper;
    private IDrawReservationRepository reservations;
    private ActivityPartakeImpl activityPartake;
    private IOrderRepository orders;

    @BeforeEach
    void configureTwoDatabasesAndRealMappers() throws Exception {
        defaultDatabase = database();
        userDatabase = database();
        stockDb = new JdbcTemplate(defaultDatabase);
        userDb = new JdbcTemplate(userDatabase);

        new ResourceDatabasePopulator(new FileSystemResource("../doc/migrations/001_draw_reservation.sql"))
                .execute(defaultDatabase);
        stockDb.execute("CREATE TABLE strategy_detail (strategy_id BIGINT, award_id VARCHAR(64), "
                + "award_surplus_count INT, PRIMARY KEY (strategy_id, award_id))");
        stockDb.update("INSERT INTO strategy_detail VALUES (?, ?, ?)", STRATEGY, AWARD, 2);

        userDb.execute("CREATE TABLE user_take_activity (take_id BIGINT PRIMARY KEY, u_id VARCHAR(64), "
                + "activity_id BIGINT, state INT)");
        userDb.execute("CREATE TABLE user_strategy_export_000 (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                + "u_id VARCHAR(64), activity_id BIGINT, order_id BIGINT, strategy_id BIGINT, "
                + "strategy_mode INT, grant_type INT, grant_date TIMESTAMP, grant_state INT, "
                + "award_id VARCHAR(64), award_type INT, award_name VARCHAR(64), award_content VARCHAR(64), "
                + "uuid VARCHAR(64) UNIQUE, mq_state INT, create_time TIMESTAMP, update_time TIMESTAMP, "
                + "UNIQUE (u_id, order_id))");

        router = new DBRouterStrategyHashCode(new DBRouterConfig(1, 1, "uId"));
        DynamicDataSource routingDataSource = new DynamicDataSource();
        routingDataSource.setDefaultTargetDataSource(defaultDatabase);
        routingDataSource.setTargetDataSources(Collections.<Object, Object>singletonMap("db01", userDatabase));
        routingDataSource.afterPropertiesSet();

        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(routingDataSource);
        factory.setPlugins(new DynamicMybatisPlugin());
        factory.setMapperLocations(new PathMatchingResourcePatternResolver()
                .getResources("classpath*:mybatis/mapper/*_Mapper.xml"));
        SqlSessionTemplate session = new SqlSessionTemplate(factory.getObject());
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(routingDataSource));

        orderMapper = session.getMapper(IUserStrategyExportDao.class);
        IStrategyDetailDao stockMapper = session.getMapper(IStrategyDetailDao.class);
        StrategyRepository strategyRepository = new StrategyRepository();
        ReflectionTestUtils.setField(strategyRepository, "strategyDetailDao", stockMapper);
        reservations = new DrawReservationRepository(session.getMapper(IDrawReservationDao.class),
                strategyRepository, stockMapper, transaction);

        UserTakeActivityRepository participation = new UserTakeActivityRepository();
        ReflectionTestUtils.setField(participation, "userStrategyExportDao", orderMapper);
        ReflectionTestUtils.setField(participation, "userTakeActivityDao", session.getMapper(IUserTakeActivityDao.class));
        activityPartake = new ActivityPartakeImpl();
        ReflectionTestUtils.setField(activityPartake, "userTakeActivityRepository", participation);
        ReflectionTestUtils.setField(activityPartake, "dbRouter", router);
        ReflectionTestUtils.setField(activityPartake, "transactionTemplate", transaction);
        ReflectionTestUtils.invokeMethod(activityPartake, "configureDrawOrderTransaction");
        orders = new OrderRepository(orderMapper, router, transaction);
    }

    @AfterEach
    void closeDatabases() {
        defaultDatabase.shutdown();
        userDatabase.shutdown();
    }

    @Test
    void sameTakeReservesStockOnlyOnceEvenWhenRequestedConcurrently() throws Exception {
        AtomicInteger selections = new AtomicInteger();
        Callable<Long> request = () -> reservations.reserve(7, USER, STRATEGY, () -> {
            selections.incrementAndGet();
            return AWARD;
        }).getId();

        Long first = concurrently(request, request);
        assertEquals(first.longValue(), reservationFor(7).getId());
        assertEquals(1, selections.get());
        assertEquals(1, stock());
    }

    @Test
    void twoDifferentTakesCompeteForTheLastPrize() throws Exception {
        stockDb.update("UPDATE strategy_detail SET award_surplus_count = 1");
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
            boolean leftWon = left.get(10, TimeUnit.SECONDS).getAwardId() != null;
            boolean rightWon = right.get(10, TimeUnit.SECONDS).getAwardId() != null;
            assertNotEquals(leftWon, rightWon);
            assertEquals(0, stock());
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void drawEntryPointRestoresStockAndDoesNotPublishWhenTheShardRejectsTheOrder() {
        PartakeResult existingTake = new PartakeResult(Constants.ResponseCode.NOT_CONSUMED_TAKE.getCode(), "resuming");
        existingTake.setTakeId(7L);
        existingTake.setStrategyId(STRATEGY);

        IActivityPartake partake = mock(IActivityPartake.class);
        when(partake.doPartake(any())).thenReturn(existingTake);
        when(partake.recordDrawOrder(any())).thenAnswer(call -> activityPartake.recordDrawOrder(call.getArgument(0)));
        when(partake.hasRecordedDraw(USER, 7L)).thenAnswer(call -> activityPartake.hasRecordedDraw(USER, 7L));

        IDrawExec draw = mock(IDrawExec.class);
        when(draw.selectAward(any())).thenReturn(AWARD);
        when(draw.resultForAward(any(), eq(AWARD))).thenReturn(new DrawResult(USER, STRATEGY,
                Constants.DrawState.SUCCESS.getCode(), new DrawAwardVO(USER, AWARD, 3, "Coupon", "test")));

        InvoicePublisher publisher = mock(InvoicePublisher.class);
        IIdGenerator ids = () -> 100L;
        ActivityDrawProcessImpl process = new ActivityDrawProcessImpl();
        ReflectionTestUtils.setField(process, "activityPartake", partake);
        ReflectionTestUtils.setField(process, "drawExec", draw);
        ReflectionTestUtils.setField(process, "reservations", reservations);
        ReflectionTestUtils.setField(process, "invoicePublisher", publisher);
        ReflectionTestUtils.setField(process, "idGeneratorMap", Collections.singletonMap(Constants.Ids.SnowFlake, ids));

        // The acquired take was removed before the write, exercising the real shard transaction's failure path.
        DrawProcessResult response = process.doDrawProcess(new DrawProcessReq(USER, ACTIVITY));
        assertEquals(Constants.ResponseCode.NO_UPDATE.getCode(), response.getCode());
        assertEquals(2, stock());
        verifyNoInteractions(publisher);
    }

    @Test
    void knownOrderFailureRestoresStockAndASecondSettlementCannotRestoreItAgain() {
        DrawReservation reserved = reservationFor(7);
        // No eligibility row exists on the user shard, so recording the order must fail.
        assertEquals(Outcome.RELEASED, reservations.settle(reserved.getId(), ignored ->
                recordOrder(7, 100) ? Outcome.RECORDED : Outcome.RELEASED));
        assertEquals(2, stock());
        assertEquals(Outcome.RELEASED, reservations.settle(reserved.getId(), ignored -> {
            fail("A released reservation must not attempt to save an order");
            return Outcome.RECORDED;
        }));
        assertEquals(2, stock());
    }

    @Test
    void crashAfterShardCommitConfirmsTheReservationWithoutRestoringStock() {
        userDb.update("INSERT INTO user_take_activity VALUES (?, ?, ?, 0)", 7, USER, ACTIVITY);
        DrawReservation reserved = reservationFor(7);

        assertThrows(IllegalStateException.class, () -> reservations.settle(reserved.getId(), ignored -> {
            assertTrue(recordOrder(7, 100));
            throw new IllegalStateException("Simulated outage before reservation commit");
        }));
        assertTrue(activityPartake.hasRecordedDraw(USER, 7L));

        runRecovery(reserved.getId());
        assertEquals(DrawReservation.State.CONFIRMED, reservationFor(7).getState());
        assertEquals(1, stock());
    }

    @Test
    void expiredReservationWithoutOrderRestoresStock() {
        DrawReservation reserved = reservationFor(7);
        runRecovery(reserved.getId());
        runRecovery(reserved.getId());
        assertEquals(2, stock());
    }

    @Test
    void exhaustedInventoryPersistsTheNonWinningDecision() {
        stockDb.update("UPDATE strategy_detail SET award_surplus_count = 0");
        DrawReservation reserved = reservationFor(7);
        assertNull(reserved.getAwardId());
        assertEquals(0, stock());
        assertEquals(reserved.getId(), reservationFor(7).getId());
    }

    @Test
    void duplicateKafkaDeliveryInvokesFulfillmentOnceAndAcknowledgesBoth() throws Exception {
        userDb.update("INSERT INTO user_take_activity VALUES (?, ?, ?, 0)", 7, USER, ACTIVITY);
        assertTrue(recordOrder(7, 100));

        DistributionGoodsFactory factory = mock(DistributionGoodsFactory.class);
        IDistributionGoods provider = mock(IDistributionGoods.class);
        when(factory.getDistributionGoodsService(3)).thenReturn(provider);
        when(provider.doDistribution(any())).thenAnswer(call ->
                new DistributionRes(USER, Constants.AwardState.SUCCESS.getCode(), "success"));

        LotteryInvoiceListener listener = new LotteryInvoiceListener();
        ReflectionTestUtils.setField(listener, "distributionGoodsFactory", factory);
        ReflectionTestUtils.setField(listener, "orders", orders);
        Acknowledgment firstAck = mock(Acknowledgment.class);
        Acknowledgment secondAck = mock(Acknowledgment.class);
        ConsumerRecord<String, String> invoice = new ConsumerRecord<>("lottery_invoice", 0, 0,
                "100", "{\"uId\":\"member-7\",\"orderId\":100,\"awardId\":\"coupon\",\"awardType\":999}");
        concurrently(() -> {
            listener.onMessage(invoice, firstAck, invoice.topic());
            return true;
        }, () -> {
            listener.onMessage(invoice, secondAck, invoice.topic());
            return true;
        });
        verify(provider, times(1)).doDistribution(argThat(goods -> goods.getOrderId() == 100L));
        verify(firstAck).acknowledge();
        verify(secondAck).acknowledge();
        assertEquals(1, grantState());
    }

    @Test
    void failedFulfillmentRemainsRetryable() {
        userDb.update("INSERT INTO user_take_activity VALUES (?, ?, ?, 0)", 7, USER, ACTIVITY);
        assertTrue(recordOrder(7, 100));

        assertThrows(IllegalStateException.class, () -> orders.deliverOnce(USER, 100L, AWARD, (type, goods) -> {
            throw new IllegalStateException("Provider unavailable");
        }));
        assertEquals(0, grantState());
        orders.deliverOnce(USER, 100L, AWARD, (type, goods) -> assertEquals(100L, goods.getOrderId()));
        assertEquals(1, grantState());
    }

    @Test
    void pendingInvoiceIsRetriedAndLateFailureCannotUndoPublishedState() {
        userDb.update("INSERT INTO user_take_activity VALUES (?, ?, ?, 0)", 7, USER, ACTIVITY);
        assertTrue(recordOrder(7, 100));
        userDb.update("UPDATE user_strategy_export_000 SET create_time = TIMESTAMPADD(MINUTE, -6, CURRENT_TIMESTAMP)");
        assertEquals(1, activityPartake.scanInvoiceMqState(1, 0).size());

        UserStrategyExport order = new UserStrategyExport();
        order.setuId(USER);
        order.setOrderId(100L);
        router.doRouter(USER);
        try {
            order.setMqState(Constants.MQState.COMPLETE.getCode());
            orderMapper.updateInvoiceMqState(order);
            order.setMqState(Constants.MQState.FAIL.getCode());
            orderMapper.updateInvoiceMqState(order);
        } finally {
            router.clear();
        }
        assertEquals(1, userDb.queryForObject("SELECT mq_state FROM user_strategy_export_000", Integer.class));
        assertTrue(activityPartake.scanInvoiceMqState(1, 0).isEmpty());
    }

    private static EmbeddedDatabase database() {
        return new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
                .setName("lottery-" + UUID.randomUUID() + ";MODE=MySQL").build();
    }

    private DrawReservation reservationFor(long takeId) {
        return reservations.reserve(takeId, USER, STRATEGY, () -> AWARD);
    }

    private boolean recordOrder(long takeId, long orderId) {
        DrawOrderVO order = new DrawOrderVO();
        order.setuId(USER);
        order.setActivityId(ACTIVITY);
        order.setTakeId(takeId);
        order.setOrderId(orderId);
        order.setStrategyId(STRATEGY);
        order.setAwardId(AWARD);
        order.setAwardType(3);
        order.setGrantState(Constants.GrantState.INIT.getCode());
        return Constants.ResponseCode.SUCCESS.getCode().equals(activityPartake.recordDrawOrder(order).getCode());
    }

    private void runRecovery(long reservationId) {
        stockDb.update("UPDATE draw_reservation SET created_at = TIMESTAMPADD(MINUTE, -6, CURRENT_TIMESTAMP) WHERE id = ?",
                reservationId);
        new DrawReservationRecovery(reservations, activityPartake).recoverExpiredReservations();
    }

    private int stock() {
        return stockDb.queryForObject("SELECT award_surplus_count FROM strategy_detail", Integer.class);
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
            assertEquals(result, right.get(10, TimeUnit.SECONDS));
            return result;
        } finally {
            workers.shutdownNow();
        }
    }
}
