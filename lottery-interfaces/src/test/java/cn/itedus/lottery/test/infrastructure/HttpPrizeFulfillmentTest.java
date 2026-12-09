package cn.itedus.lottery.test.infrastructure;

import cn.itedus.lottery.common.Constants.AwardType;
import cn.itedus.lottery.domain.award.model.req.GoodsReq;
import cn.itedus.lottery.infrastructure.award.HttpPrizeFulfillment;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.client.MockServerRestTemplateCustomizer;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;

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
        RestTemplateBuilder builder = new RestTemplateBuilder();
        MockServerRestTemplateCustomizer server = new MockServerRestTemplateCustomizer();
        HttpPrizeFulfillment fulfillment = new HttpPrizeFulfillment(builder.customizers(server), PROVIDER, false);
        MockRestServiceServer mockProvider = server.getServer();

        mockProvider.expect(twice(), requestTo(PROVIDER))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", "biglottery-award-100"))
                .andExpect(jsonPath("$.orderId").value("100"))
                .andExpect(jsonPath("$.awardId").value("coupon"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        fulfillment.deliver(AwardType.CouponGoods, GOODS);
        fulfillment.deliver(AwardType.CouponGoods, GOODS);
        mockProvider.verify();
    }

    @Test
    void acceptedForProcessingIsNotAConfirmation() {
        MockServerRestTemplateCustomizer server = new MockServerRestTemplateCustomizer();
        HttpPrizeFulfillment fulfillment = new HttpPrizeFulfillment(
                new RestTemplateBuilder().customizers(server), PROVIDER, false);
        server.getServer().expect(requestTo(PROVIDER)).andRespond(withStatus(HttpStatus.ACCEPTED));

        assertThrows(IllegalStateException.class, () -> fulfillment.deliver(AwardType.CouponGoods, GOODS));
        server.getServer().verify();
    }

    @Test
    void absentProviderRequiresExplicitSimulation() {
        assertThrows(IllegalStateException.class, () ->
                new HttpPrizeFulfillment(new RestTemplateBuilder(), "", false).deliver(AwardType.CouponGoods, GOODS));
        new HttpPrizeFulfillment(new RestTemplateBuilder(), "", true).deliver(AwardType.CouponGoods, GOODS);
    }
}
