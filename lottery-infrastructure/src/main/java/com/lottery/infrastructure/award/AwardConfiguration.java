package com.lottery.infrastructure.award;

import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AwardProviderProperties.class)
class AwardConfiguration {

    @Bean
    HttpPrizeFulfillment prizeFulfillment(RestClient.Builder builder, AwardProviderProperties properties) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build());
        requests.setReadTimeout(properties.readTimeout());
        return new HttpPrizeFulfillment(builder.requestFactory(requests).build(), properties);
    }
}
