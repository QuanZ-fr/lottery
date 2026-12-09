package com.lottery.infrastructure.award;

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
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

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
        return new AwardProviderProperties(url, simulation, Duration.ofSeconds(1), Duration.ofSeconds(1));
    }
}
