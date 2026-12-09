package com.lottery.interfaces.security;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How user tokens are verified, bound from {@code lottery.security}. Set one of the two:
 *
 * @param issuerUri identity provider such as a Keycloak realm; tokens are RS256 and checked with its public keys
 * @param jwtSecret shared HS256 key of at least 32 bytes, for local runs and tests without an identity provider
 * @param audience when set, tokens must name this audience
 */
@ConfigurationProperties("lottery.security")
public record LotterySecurityProperties(URI issuerUri, String jwtSecret, String audience) {}
