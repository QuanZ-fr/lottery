package cn.itedus.lottery.infrastructure.award;

import cn.itedus.lottery.common.Constants.AwardType;
import cn.itedus.lottery.domain.award.model.req.GoodsReq;
import cn.itedus.lottery.domain.award.service.goods.PrizeFulfillment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class HttpPrizeFulfillment implements PrizeFulfillment {

    private static final Logger logger = LoggerFactory.getLogger(HttpPrizeFulfillment.class);

    private final RestTemplate client;
    private final URI provider;
    private final boolean simulationEnabled;

    public HttpPrizeFulfillment(RestTemplateBuilder builder,
                                @Value("${lottery.award.provider-url:}") String providerUrl,
                                @Value("${lottery.award.simulation-enabled:false}") boolean simulationEnabled) {
        this.client = builder.setConnectTimeout(Duration.ofSeconds(2)).setReadTimeout(Duration.ofSeconds(3)).build();
        this.provider = providerUrl.trim().isEmpty() ? null : URI.create(providerUrl.trim());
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
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", "biglottery-award-" + orderId);

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("orderId", orderId);
        request.put("userId", goods.getuId());
        request.put("awardId", goods.getAwardId());
        request.put("awardType", type.getCode());
        request.put("awardContent", goods.getAwardContent());

        ResponseEntity<Void> response = client.postForEntity(provider, new HttpEntity<>(request, headers), Void.class);
        HttpStatus status = response.getStatusCode();
        if (status != HttpStatus.OK && status != HttpStatus.CREATED && status != HttpStatus.NO_CONTENT) {
            throw new IllegalStateException("Award provider did not confirm delivery for order " + orderId);
        }
    }
}
