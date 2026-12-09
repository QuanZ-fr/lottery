package com.lottery;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * End-to-end check against real MySQL, Redis and Kafka (run with {@code mvn verify -Pintegration}, needs Docker):
 * a draw over HTTP records the order in the user's shard, and the Kafka consumer then delivers the prize.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LotteryApplicationIT {

    private static final String SECRET = "integration-test-secret-integration!";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("lottery").withUsername("lottery").withPassword("lottery")
            .withCopyFileToContainer(MountableFile.forHostPath("../docker/mysql-init.sql"),
                    "/docker-entrypoint-initdb.d/init.sql");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4").withExposedPorts(6379);

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String host = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306) + "/";
        registry.add("lottery.datasource.main.url", () -> host + "lottery");
        registry.add("lottery.datasource.shards[0].url", () -> host + "lottery_01");
        registry.add("lottery.datasource.shards[1].url", () -> host + "lottery_02");
        registry.add("lottery.datasource.demo-data", () -> "true");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("lottery.security.jwt-secret", () -> SECRET);
        registry.add("lottery.award.simulation-enabled", () -> "true");
    }

    @LocalServerPort
    int port;

    @Test
    void drawIsRecordedAndThePrizeIsDelivered() throws Exception {
        String user = "it-user-" + System.nanoTime();
        @SuppressWarnings("unchecked")
        Map<String, Object> response = RestClient.create("http://localhost:" + port)
                .post().uri("/api/v1/activities/100001/draws")
                .header("Authorization", "Bearer " + token(user))
                .retrieve().body(Map.class);
        assertNotNull(response);
        // The demo strategy's award rates add up to 100%, so a draw with stock left always wins.
        assertEquals(Boolean.TRUE, response.get("won"));
        awaitDelivered(user);
    }

    private void awaitDelivered(String user) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            for (String shard : new String[]{"lottery_01", "lottery_02"}) {
                JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(
                        "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306) + "/" + shard,
                        "lottery", "lottery"));
                for (int table = 0; table < 4; table++) {
                    Integer delivered = db.queryForObject(
                            "SELECT COUNT(*) FROM user_strategy_export_%03d WHERE u_id = ? AND grant_state = 1".formatted(table),
                            Integer.class, user);
                    if (delivered != null && delivered > 0) {
                        assertEquals(1, delivered);
                        return;
                    }
                }
            }
            Thread.sleep(500);
        }
        fail("Prize was not delivered within 30 seconds");
    }

    private static String token(String user) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
                .subject(user).expirationTime(new Date(System.currentTimeMillis() + 60_000)).build());
        jwt.sign(new MACSigner(SECRET.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
