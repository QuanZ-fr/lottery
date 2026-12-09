package com.lottery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.lottery.interfaces.web.TestTokens;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
        registry.add("lottery.datasource.main.url", () -> jdbcUrl("lottery"));
        registry.add("lottery.datasource.shards[0].url", () -> jdbcUrl("lottery_01"));
        registry.add("lottery.datasource.shards[1].url", () -> jdbcUrl("lottery_02"));
        registry.add("lottery.datasource.demo-data", () -> "true");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("lottery.security.jwt-secret", () -> TestTokens.SECRET);
        registry.add("lottery.award.simulation-enabled", () -> "true");
        registry.add("management.server.port", () -> "0");
    }

    @LocalServerPort
    int port;

    @LocalManagementPort
    int managementPort;

    @Test
    void demoDrawIsRecordedAndThePrizeIsDelivered() {
        String user = "it-user-" + System.nanoTime();

        Map<?, ?> response = draw(user, 100001L, "demo-draw");
        assertThat(draw(user, 100001L, "demo-draw")).isEqualTo(response);

        // The demo strategy's rates add up to 100%, so a draw with stock left always wins.
        assertThat(response.get("won")).isEqualTo(true);
        awaitDelivered(user);
    }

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
                  "strategy": {"strategyId": 30001, "mode": "SINGLE",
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
