package com.lottery.interfaces.web.support;

import com.lottery.infrastructure.cache.RedisRateLimiter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RateLimitProperties.class)
public class WebConfiguration implements WebMvcConfigurer {

    private final RedisRateLimiter limiter;
    private final RateLimitProperties rateLimit;

    public WebConfiguration(RedisRateLimiter limiter, RateLimitProperties rateLimit) {
        this.limiter = limiter;
        this.rateLimit = rateLimit;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new DrawRateLimitInterceptor(limiter, rateLimit))
                .addPathPatterns("/api/v1/activities/*/draws", "/api/v1/draws/**");
    }
}
