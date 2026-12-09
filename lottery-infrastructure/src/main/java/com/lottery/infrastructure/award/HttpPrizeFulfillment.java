package com.lottery.infrastructure.award;

import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.DeliveryRequest;
import com.lottery.domain.award.PrizeFulfillment;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Sends coupons, redeem codes and physical prizes to the prize provider as a JSON {@code POST}.
 *
 * <p>The provider must deduplicate on the {@code Idempotency-Key} header: a retry after a timeout sends the same
 * key, so the user never gets the prize twice. Only 200, 201 and 204 count as delivered; anything else, a
 * timeout included, throws so that the Kafka listener retries.
 */
public class HttpPrizeFulfillment implements PrizeFulfillment {

    private static final Logger log = LoggerFactory.getLogger(HttpPrizeFulfillment.class);
    private static final Set<HttpStatusCode> DELIVERED =
            Set.of(HttpStatus.OK, HttpStatus.CREATED, HttpStatus.NO_CONTENT);

    private final RestClient client;
    private final AwardProviderProperties properties;

    public HttpPrizeFulfillment(RestClient client, AwardProviderProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public void deliver(AwardType type, DeliveryRequest request) {
        if (properties.providerUrl() == null) {
            if (!properties.simulationEnabled()) {
                throw new IllegalStateException("No prize provider configured (lottery.award.provider-url)");
            }
            log.info("Simulated prize delivery for order {}", request.orderId());
            return;
        }
        String orderId = String.valueOf(request.orderId());
        Object awardType =
                properties.typeFormat() == AwardProviderProperties.TypeFormat.CODE ? type.code() : type.name();
        HttpStatusCode status = client.post()
                .uri(properties.providerUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "lottery-award-" + orderId)
                .body(new ProviderRequest(
                        orderId, request.userId(), request.awardId(), awardType, request.awardContent()))
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
        if (!DELIVERED.contains(status)) {
            throw new IllegalStateException("Prize provider answered " + status + " for order " + orderId);
        }
    }

    /** Body sent to the provider. The order id is a string so that JavaScript clients keep all 64 bits. */
    record ProviderRequest(String orderId, String userId, String awardId, Object awardType, String awardContent) {}
}
