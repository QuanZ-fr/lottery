package com.lottery.infrastructure.award;

import com.lottery.common.Constants.AwardType;
import com.lottery.domain.award.model.req.GoodsReq;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class HttpPrizeFulfillmentTest {

    private static final String PROVIDER = "https://provider.test/awards";
    private static final GoodsReq GOODS = new GoodsReq("member", 100L, "coupon", "Coupon", "SKU-1");

    @Test
    void retriesUseTheSameProviderIdempotencyKey() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer provider = MockRestServiceServer.bindTo(builder).build();
        HttpPrizeFulfillment fulfillment = new HttpPrizeFulfillment(builder, PROVIDER, false);

        provider.expect(twice(), requestTo(PROVIDER))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", "lottery-award-100"))
                .andExpect(jsonPath("$.orderId").value("100"))
                .andExpect(jsonPath("$.awardId").value("coupon"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        fulfillment.deliver(AwardType.CouponGoods, GOODS);
        fulfillment.deliver(AwardType.CouponGoods, GOODS);
        provider.verify();
    }

    @Test
    void acceptedForProcessingIsNotAConfirmation() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer provider = MockRestServiceServer.bindTo(builder).build();
        HttpPrizeFulfillment fulfillment = new HttpPrizeFulfillment(builder, PROVIDER, false);
        provider.expect(requestTo(PROVIDER)).andRespond(withStatus(HttpStatus.ACCEPTED));

        assertThrows(IllegalStateException.class, () -> fulfillment.deliver(AwardType.CouponGoods, GOODS));
        provider.verify();
    }

    @Test
    void absentProviderRequiresExplicitSimulation() {
        assertThrows(IllegalStateException.class, () ->
                new HttpPrizeFulfillment("", false).deliver(AwardType.CouponGoods, GOODS));
        new HttpPrizeFulfillment("", true).deliver(AwardType.CouponGoods, GOODS);
    }
}
