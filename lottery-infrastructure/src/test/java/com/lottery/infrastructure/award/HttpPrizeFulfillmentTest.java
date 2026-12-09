package com.lottery.infrastructure.award;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryRequest;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class HttpPrizeFulfillmentTest {

    private static final URI PROVIDER = URI.create("https://provider.test/awards");
    private static final DeliveryRequest REQUEST = new DeliveryRequest(100L, "member", "coupon", "Coupon", "SKU-1");

    @Test
    void retriesUseTheSameIdempotencyKey() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer provider = MockRestServiceServer.bindTo(builder).build();
        HttpPrizeFulfillment fulfillment = new HttpPrizeFulfillment(builder.build(), properties(PROVIDER, false));

        provider.expect(twice(), requestTo(PROVIDER))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", "lottery-award-100"))
                .andExpect(jsonPath("$.orderId").value("100"))
                .andExpect(jsonPath("$.awardType").value("COUPON"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        fulfillment.deliver(AwardType.COUPON, REQUEST);
        fulfillment.deliver(AwardType.COUPON, REQUEST);
        provider.verify();
    }

    @Test
    void legacyProviderReceivesOneAwardWhenTheFirstResponseTimesOut() throws Exception {
        HttpServer provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        Set<String> delivered = ConcurrentHashMap.newKeySet();
        var receivedKeys = new ConcurrentLinkedQueue<String>();
        var receivedBodies = new ConcurrentLinkedQueue<String>();
        CountDownLatch releaseFirstResponse = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            provider.setExecutor(workers);
            provider.createContext("/awards", exchange -> {
                try (exchange) {
                    String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
                    receivedKeys.add(key);
                    receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    if (delivered.add(key)) {
                        try {
                            releaseFirstResponse.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                        }
                        return;
                    }
                    exchange.sendResponseHeaders(204, -1);
                }
            });
            provider.start();
            try {
                URI url = URI.create("http://127.0.0.1:" + provider.getAddress().getPort() + "/awards");
                var settings = new AwardProviderProperties(
                        url,
                        false,
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(1),
                        AwardProviderProperties.TypeFormat.CODE);
                var fulfillment = new AwardConfiguration().prizeFulfillment(RestClient.builder(), settings);

                assertThatThrownBy(() -> fulfillment.deliver(AwardType.COUPON, REQUEST))
                        .isInstanceOf(ResourceAccessException.class)
                        .hasRootCauseInstanceOf(java.net.http.HttpTimeoutException.class);
                assertThat(delivered).containsExactly("lottery-award-100");
                releaseFirstResponse.countDown();

                fulfillment.deliver(AwardType.COUPON, REQUEST);

                assertThat(receivedKeys).containsExactly("lottery-award-100", "lottery-award-100");
                JsonMapper json = JsonMapper.builder().build();
                assertThat(receivedBodies).hasSize(2).allSatisfy(body -> {
                    var request = json.readTree(body);
                    assertThat(request.path("awardType").isIntegralNumber()).isTrue();
                    assertThat(request.path("awardType").asInt()).isEqualTo(3);
                    assertThat(request.path("orderId").asString()).isEqualTo("100");
                });
                assertThat(delivered).hasSize(1);
            } finally {
                releaseFirstResponse.countDown();
                provider.stop(0);
            }
        }
    }

    @Test
    void acceptedForProcessingIsNotAConfirmation() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer provider = MockRestServiceServer.bindTo(builder).build();
        HttpPrizeFulfillment fulfillment = new HttpPrizeFulfillment(builder.build(), properties(PROVIDER, false));
        provider.expect(requestTo(PROVIDER)).andRespond(withStatus(HttpStatus.ACCEPTED));

        assertThatThrownBy(() -> fulfillment.deliver(AwardType.COUPON, REQUEST))
                .isInstanceOf(IllegalStateException.class);
        provider.verify();
    }

    @Test
    void missingProviderNeedsExplicitSimulation() {
        RestClient client = RestClient.create();
        assertThatThrownBy(() ->
                        new HttpPrizeFulfillment(client, properties(null, false)).deliver(AwardType.COUPON, REQUEST))
                .isInstanceOf(IllegalStateException.class);
        assertThatCode(() ->
                        new HttpPrizeFulfillment(client, properties(null, true)).deliver(AwardType.COUPON, REQUEST))
                .doesNotThrowAnyException();
    }

    @Test
    void providerUrlMustBeHttp() {
        assertThatThrownBy(() -> properties(URI.create("ftp://provider.test"), false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static AwardProviderProperties properties(URI url, boolean simulation) {
        return new AwardProviderProperties(
                url, simulation, Duration.ofSeconds(1), Duration.ofSeconds(1), AwardProviderProperties.TypeFormat.NAME);
    }
}
