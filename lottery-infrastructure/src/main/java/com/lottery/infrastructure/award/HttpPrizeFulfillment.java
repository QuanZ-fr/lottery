package com.lottery.infrastructure.award;

import com.lottery.common.Constants.AwardType;
import com.lottery.domain.award.model.req.GoodsReq;
import com.lottery.domain.award.service.goods.PrizeFulfillment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Sends coupons, redeem codes and physical prizes to an external award provider.
 * <p>
 * The provider must deduplicate on the {@code Idempotency-Key} header: a retry after a timeout sends
 * the same key, so the user is never given the prize twice. Only 200, 201 and 204 count as delivered.
 */
@Component
public class HttpPrizeFulfillment implements PrizeFulfillment {

    private static final Logger logger = LoggerFactory.getLogger(HttpPrizeFulfillment.class);
    private static final Set<HttpStatusCode> DELIVERED = Set.of(HttpStatus.OK, HttpStatus.CREATED, HttpStatus.NO_CONTENT);

    private final RestClient client;
    private final URI provider;
    private final boolean simulationEnabled;

    @Autowired
    public HttpPrizeFulfillment(@Value("${lottery.award.provider-url:}") String providerUrl,
                                @Value("${lottery.award.simulation-enabled:false}") boolean simulationEnabled) {
        this(RestClient.builder().requestFactory(timeouts()), providerUrl, simulationEnabled);
    }

    HttpPrizeFulfillment(RestClient.Builder builder, String providerUrl, boolean simulationEnabled) {
        this.client = builder.build();
        this.provider = providerUrl.isBlank() ? null : URI.create(providerUrl.trim());
        this.simulationEnabled = simulationEnabled;
        if (provider != null && (!("https".equals(provider.getScheme()) || "http".equals(provider.getScheme()))
                || provider.getHost() == null)) {
            throw new IllegalArgumentException("Award provider URL must be an absolute HTTP or HTTPS URL");
        }
    }

    @Override
    public void deliver(AwardType type, GoodsReq goods) {
        if (provider == null) {
            if (!simulationEnabled) {
                throw new IllegalStateException("Award provider is not configured for " + type);
            }
            logger.info("Simulated award delivery for order {}", goods.getOrderId());
            return;
        }

        String orderId = goods.getOrderId().toString();
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("orderId", orderId);
        request.put("userId", goods.getuId());
        request.put("awardId", goods.getAwardId());
        request.put("awardType", type.getCode());
        request.put("awardContent", goods.getAwardContent());

        HttpStatusCode status = client.post().uri(provider)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "lottery-award-" + orderId)
                .body(request)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
        if (!DELIVERED.contains(status)) {
            throw new IllegalStateException("Award provider did not confirm delivery for order " + orderId);
        }
    }

    private static JdkClientHttpRequestFactory timeouts() {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        requests.setReadTimeout(Duration.ofSeconds(3));
        return requests;
    }
}
