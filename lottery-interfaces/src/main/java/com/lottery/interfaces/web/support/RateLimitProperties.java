package com.lottery.interfaces.web.support;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Draws allowed per user and window, bound from {@code lottery.rate-limit}. */
@ConfigurationProperties("lottery.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("5") int draws,
        @DefaultValue("1s") Duration window) {}
