package com.lottery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.lottery.domain.activity.NewTake;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.IdGenerator;
import com.lottery.domain.shared.LotteryException;
import com.lottery.infrastructure.award.HttpPrizeFulfillment;
import com.lottery.infrastructure.sharding.HashShardRouter;
import com.lottery.interfaces.web.TestTokens;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * End-to-end check against real MySQL, Redis and Kafka (run with {@code mvn verify -Pintegration}, needs Docker).
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LotteryApplicationIT {

    private static final String LEGACY_USER = "it-legacy-member";
    private static final long LEGACY_ORDER = 987654321;
    private static final long LEGACY_MANUAL_ORDER = 987654322;
    private static final long RELEASED_MANUAL_ORDER = 987654323;
    private static final long UNAPPROVED_MANUAL_ORDER = 987654324;

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("lottery")
            .withUsername("lottery")
            .withPassword("lottery")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../docker/mysql-init.sql"), "/docker-entrypoint-initdb.d/init.sql");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4").withExposedPorts(6379);

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        seedLegacyOrder();
        registry.add("lottery.datasource.main.url", () -> jdbcUrl("lottery"));
        registry.add("lottery.datasource.shards[0].url", () -> jdbcUrl("lottery_01"));
        registry.add("lottery.datasource.shards[1].url", () -> jdbcUrl("lottery_02"));
        registry.add("lottery.datasource.demo-data", () -> "true");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("lottery.security.jwt-secret", () -> TestTokens.SECRET);
        registry.add("lottery.kafka.legacy-topics-enabled", () -> "true");
        registry.add("lottery.award.simulation-enabled", () -> "true");
        registry.add("management.server.port", () -> "0");
    }

    @LocalServerPort
    int port;

    @LocalManagementPort
    int managementPort;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private ParticipationRepository participations;

    @Autowired
    private IdGenerator ids;

    @Autowired
    private StringRedisTemplate redis;

    @MockitoSpyBean
    private HttpPrizeFulfillment fulfillment;

    @Test
    void oldInvoiceIsDeliveredAndReplayOnTheNewTopicIsAcknowledgedWithoutAnotherDelivery() throws Exception {
        String user = LEGACY_USER;
        long orderId = LEGACY_ORDER;
        String key = Long.toString(orderId);
        kafka.send("lottery_invoice", key, """
                {"uId":"%s","orderId":%d,"awardId":"legacy-coupon","awardType":3,"awardContent":"old"}
                """.formatted(user, orderId)).get(10, TimeUnit.SECONDS);
        awaitDelivered(user);

        var replay = kafka.send("lottery.invoices", key, """
                {"userId":"%s","orderId":%d,"awardId":"legacy-coupon","awardType":"COUPON"}
                """.formatted(user, orderId))
                .get(10, TimeUnit.SECONDS)
                .getRecordMetadata();
        awaitCommittedOffset(new TopicPartition(replay.topic(), replay.partition()), replay.offset() + 1);

        verify(fulfillment)
                .deliver(
                        eq(AwardType.COUPON),
                        argThat(request -> request.orderId() == orderId
                                && request.awardContent().equals("SKU-1")));
    }

    @Test
    void stockRecoveryAndAConcurrentWriterCannotBothWinOnMysql() throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            for (int attempt = 0; attempt < 4; attempt++) {
                String user = "it-stock-race-" + attempt;
                long takeId = ids.nextId();
                NewTake take = new NewTake(
                        takeId, user, 499001L, "Race", 49901L, 1, 1, LocalDateTime.now(ZoneOffset.UTC), null);
                CountDownLatch start = new CountDownLatch(1);
                var writer = workers.submit(() -> {
                    start.await();
                    try {
                        participations.record(take);
                        return true;
                    } catch (LotteryException failure) {
                        assertThat(failure.code()).isEqualTo(ErrorCode.CONCURRENT_REQUEST);
                        return false;
                    }
                });
                var recovery = workers.submit(() -> {
                    start.await();
                    return participations.settleExpiredStock(user, takeId);
                });
                start.countDown();

                boolean recorded = writer.get(10, TimeUnit.SECONDS);
                assertThat(recovery.get(10, TimeUnit.SECONDS)).isEqualTo(recorded);
                assertThat(participations.takeState(user, takeId).isPresent()).isEqualTo(recorded);
            }
        }
    }

    private static boolean legacyOrdersSeeded;

    /** Spring can evaluate the dynamic properties more than once; the old schema is seeded only the first time. */
    private static synchronized void seedLegacyOrder() {
        if (legacyOrdersSeeded) {
            return;
        }
        legacyOrdersSeeded = true;
        var location = new HashShardRouter(2, 4).locate(LEGACY_USER);
        String shard = "lottery_%02d".formatted(location.database());
        var dataSource = new DriverManagerDataSource(jdbcUrl(shard), "lottery", "lottery");
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration/shard")
                .target("2")
                .load()
                .migrate();

        new JdbcTemplate(dataSource)
                .update("""
                INSERT INTO user_strategy_export_%s
                    (u_id, order_id, grant_state, award_id, award_type, award_name, award_content, uuid, mq_state)
                VALUES (?, ?, 0, 'legacy-coupon', 3, 'Coupon', 'SKU-1', ?, 1)
                """.formatted(location.tableSuffix()), LEGACY_USER, LEGACY_ORDER, LEGACY_USER);
        // A manual grant from before version 7, never seen by an operator.
        new JdbcTemplate(dataSource).update("""
                INSERT INTO user_strategy_export_%s
                    (u_id, order_id, grant_type, grant_state, award_id, award_type, uuid, mq_state, create_time)
                VALUES (?, ?, 3, 0, 'legacy-coupon', 3, 'legacy-manual', 0, TIMESTAMPADD(DAY, -1, NOW(3)))
                """.formatted(location.tableSuffix()), LEGACY_USER, LEGACY_MANUAL_ORDER);

        // From version 7 on, manual grants are created held: one is still waiting for approval, the other was
        // released by an operator but not delivered yet when version 8 runs.
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration/shard")
                .target("7")
                .load()
                .migrate();
        new JdbcTemplate(dataSource).update("""
                INSERT INTO user_strategy_export_%s
                    (user_id, order_id, grant_type, grant_state, award_id, award_type, uuid, mq_state)
                VALUES (?, ?, 3, 0, 'legacy-coupon', 3, 'released-manual', 0)
                """.formatted(location.tableSuffix()), LEGACY_USER, RELEASED_MANUAL_ORDER);
        new JdbcTemplate(dataSource)
                .update("""
                INSERT INTO user_strategy_export_%s
                    (user_id, order_id, grant_type, grant_state, award_id, award_type, uuid, mq_state)
                VALUES (?, ?, 3, 2, 'legacy-coupon', 3, 'unapproved-manual', 0)
                """.formatted(location.tableSuffix()), LEGACY_USER, UNAPPROVED_MANUAL_ORDER);
    }

    @Test
    void upgradeLeavesNoUndeliveredManualGrantWithoutAHold() {
        var location = new HashShardRouter(2, 4).locate(LEGACY_USER);
        JdbcTemplate shard = new JdbcTemplate(new DriverManagerDataSource(
                jdbcUrl("lottery_%02d".formatted(location.database())), "lottery", "lottery"));
        String grantState =
                "SELECT grant_state FROM user_strategy_export_%s WHERE order_id = ?".formatted(location.tableSuffix());

        assertThat(shard.queryForObject(grantState, Integer.class, LEGACY_MANUAL_ORDER))
                .isEqualTo(2);
        assertThat(shard.queryForObject(grantState, Integer.class, UNAPPROVED_MANUAL_ORDER))
                .isEqualTo(2);
        // The database holds no proof of the release, so version 8 holds it again: an operator releases it
        // once more. Holding too much never pays a prize without approval.
        assertThat(shard.queryForObject(grantState, Integer.class, RELEASED_MANUAL_ORDER))
                .isEqualTo(2);
    }

    private static void awaitCommittedOffset(TopicPartition partition, long expectedOffset) throws Exception {
        try (Admin admin =
                Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
            while (Instant.now().isBefore(deadline)) {
                OffsetAndMetadata offset = admin.listConsumerGroupOffsets("lottery")
                        .partitionsToOffsetAndMetadata()
                        .get(5, TimeUnit.SECONDS)
                        .get(partition);
                if (offset != null && offset.offset() >= expectedOffset) {
                    return;
                }
                Thread.sleep(100);
            }
            fail("Replay was not acknowledged on " + partition);
        }
    }

    @Test
    void demoDrawIsRecordedAndThePrizeIsDelivered() {
        String user = "it-user-" + System.nanoTime();

        Map<?, ?> response = draw(user, 100001L, "demo-draw");
        assertThat(draw(user, 100001L, "demo-draw")).isEqualTo(response);

        // The demo strategy's rates add up to 100%, so a draw with stock left always wins.
        assertThat(response.get("won")).isEqualTo(true);
        awaitDelivered(user);
    }

    /** The strategy id is above 2^31: ids are 64-bit in every table. */
    @Test
    void activityCreatedThroughTheAdminApiCanBeDrawnOnceStarted() {
        String admin = TestTokens.withRoles("nora", "lottery-admin");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String activity = """
                {
                  "activityId": 300001, "name": "Launch draw",
                  "beginTime": "%s", "endTime": "%s",
                  "stock": 10, "participationsPerUser": 1,
                  "awards": [{"awardId": "L-1", "type": "COUPON", "name": "Voucher", "content": "5 EUR"}],
                  "strategy": {"strategyId": 2147483648, "mode": "SINGLE",
                               "awards": [{"awardId": "L-1", "count": 10, "rate": 1}]}
                }
                """.formatted(now.minusHours(1), now.plusDays(1));

        RestClient client = client();
        client.post()
                .uri("/api/v1/admin/activities")
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .body(activity)
                .retrieve()
                .toBodilessEntity();
        for (String action : new String[] {"submit", "approve", "start"}) {
            client.post()
                    .uri("/api/v1/admin/activities/300001/actions/{action}", action)
                    .header("Authorization", admin)
                    .retrieve()
                    .toBodilessEntity();
        }
        assertThat(client.get()
                        .uri("/api/v1/admin/activities/300001")
                        .header("Authorization", admin)
                        .retrieve()
                        .body(Map.class)
                        .get("state"))
                .isEqualTo("RUNNING");

        String user = "it-launch-" + System.nanoTime();
        Map<?, ?> response = draw(user, 300001L, "launch-draw");
        assertThat(draw(user, 300001L, "launch-draw")).isEqualTo(response);
        assertThat(response.get("activityId")).isEqualTo("300001");
        assertThat(response.get("won")).isEqualTo(true);
        assertThat(((Map<?, ?>) response.get("prize")).get("type")).isEqualTo("COUPON");
        awaitDelivered(user);

        // One participation per user.
        int secondDraw = client.post()
                .uri("/api/v1/activities/300001/draws")
                .header("Authorization", TestTokens.user(user))
                .exchange((request, reply) -> reply.getStatusCode().value());
        assertThat(secondDraw).isEqualTo(422);
    }

    @Test
    void prometheusIsAvailableOnTheSeparateManagementPort() {
        assertThat(managementPort).isNotEqualTo(port);
        String exposition = RestClient.create("http://localhost:" + managementPort)
                .get()
                .uri("/actuator/prometheus")
                .retrieve()
                .body(String.class);
        assertThat(exposition).contains("jvm_memory_used_bytes");
        int applicationStatus = client().get()
                .uri("/actuator/prometheus")
                .exchange((request, reply) -> reply.getStatusCode().value());
        assertThat(applicationStatus).isNotEqualTo(200);
    }

    /** Redis can come back with an old counter (failover to a lagging replica, backup): the database still caps. */
    @Test
    void aRedisCounterRestoredFromAnOldStateCannotSellMoreThanTheStock() {
        startActivity(300002, 30002, 2);
        String prefix = "it-small-" + System.nanoTime() + "-";
        draw(prefix + 1, 300002L, "small-1");
        draw(prefix + 2, 300002L, "small-2");

        // The counter now says one unit is used, as before the second draw.
        redis.opsForValue().set("lottery:activity:300002:stock-used", "1");

        assertSoldOut(prefix + 3, 300002L);
        assertThat(claimed(300002)).isEqualTo(2);
    }

    /** An activity from before the ledger starts it from the participations recorded, not the stock shown. */
    @Test
    void theLedgerOfAnEarlierActivityStartsFromTheRecordedParticipations() {
        startActivity(300003, 30003, 2);
        String prefix = "it-ledger-" + System.nanoTime() + "-";
        draw(prefix + 1, 300003L, "ledger-1");
        // As main version 8 leaves an activity of an earlier version: claimed count unknown, ledger not started.
        // The first participation's claim is left unconfirmed, as by a process that stopped right after
        // recording it: it must still count once, not twice.
        mainDb().update("UPDATE activity SET stock_claimed = 0, stock_ledger_ready = FALSE WHERE activity_id = 300003");
        mainDb().update("UPDATE activity_stock_claim SET confirmed = FALSE WHERE activity_id = 300003");

        draw(prefix + 2, 300003L, "ledger-2");
        assertThat(claimed(300003)).isEqualTo(2);
        assertSoldOut(prefix + 3, 300003L);
        assertThat(mainDb().queryForObject(
                                "SELECT COUNT(*) FROM activity_stock_claim WHERE activity_id = 300003 AND NOT confirmed",
                                Integer.class))
                .isZero();
    }

    private void startActivity(long activityId, long strategyId, int stock) {
        String admin = TestTokens.withRoles("nora", "lottery-admin");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        RestClient client = client();
        client.post()
                .uri("/api/v1/admin/activities")
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                {
                  "activityId": %d, "name": "Small draw",
                  "beginTime": "%s", "endTime": "%s",
                  "stock": %d, "participationsPerUser": 1,
                  "awards": [{"awardId": "S-%d", "type": "COUPON", "name": "Voucher", "content": "5 EUR"}],
                  "strategy": {"strategyId": %d, "mode": "SINGLE",
                               "awards": [{"awardId": "S-%d", "count": 10, "rate": 1}]}
                }
                """.formatted(
                        activityId, now.minusHours(1), now.plusDays(1), stock, activityId, strategyId, activityId))
                .retrieve()
                .toBodilessEntity();
        for (String action : new String[] {"submit", "approve", "start"}) {
            client.post()
                    .uri("/api/v1/admin/activities/{id}/actions/{action}", activityId, action)
                    .header("Authorization", admin)
                    .retrieve()
                    .toBodilessEntity();
        }
    }

    private void assertSoldOut(String user, long activityId) {
        assertThatThrownBy(() -> draw(user, activityId, user))
                .isInstanceOfSatisfying(HttpClientErrorException.class, e -> assertThat(e.getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    private static int claimed(long activityId) {
        return mainDb().queryForObject(
                        "SELECT stock_claimed FROM activity WHERE activity_id = ?", Integer.class, activityId);
    }

    private static JdbcTemplate mainDb() {
        return new JdbcTemplate(new DriverManagerDataSource(jdbcUrl("lottery"), "lottery", "lottery"));
    }

    private Map<?, ?> draw(String user, long activityId, String requestKey) {
        return client().post()
                .uri("/api/v1/activities/{id}/draws", activityId)
                .header("Authorization", TestTokens.user(user))
                .header("Idempotency-Key", requestKey)
                .retrieve()
                .body(Map.class);
    }

    private RestClient client() {
        return RestClient.create("http://localhost:" + port);
    }

    private static void awaitDelivered(String user) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            for (String shard : new String[] {"lottery_01", "lottery_02"}) {
                JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(jdbcUrl(shard), "lottery", "lottery"));
                for (int table = 0; table < 4; table++) {
                    Integer delivered = db.queryForObject(
                            "SELECT COUNT(*) FROM user_strategy_export_%03d WHERE user_id = ? AND grant_state = 1"
                                    .formatted(table),
                            Integer.class,
                            user);
                    if (delivered != null && delivered > 0) {
                        assertThat(delivered).isEqualTo(1);
                        return;
                    }
                }
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("Interrupted");
            }
        }
        fail("Prize was not delivered within 30 seconds");
    }

    private static String jdbcUrl(String database) {
        return "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306) + "/" + database;
    }
}
