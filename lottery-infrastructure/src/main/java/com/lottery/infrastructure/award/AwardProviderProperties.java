package com.lottery.infrastructure.award;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Prize provider settings, bound from {@code lottery.award}.
 *
 * @param providerUrl endpoint receiving delivery requests; without it deliveries fail and are retried
 * @param simulationEnabled pretend deliveries succeed when no provider is set (local runs only)
 */
@ConfigurationProperties("lottery.award")
public record AwardProviderProperties(
        URI providerUrl,
        @DefaultValue("false") boolean simulationEnabled,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout,
        @DefaultValue("NAME") TypeFormat typeFormat) {

    public enum TypeFormat {
        NAME,
        CODE
    }

    public AwardProviderProperties {
        if (providerUrl != null
                && (providerUrl.getHost() == null
                        || !("https".equals(providerUrl.getScheme()) || "http".equals(providerUrl.getScheme())))) {
            throw new IllegalArgumentException("lottery.award.provider-url must be an absolute HTTP or HTTPS URL");
        }
    }
}
