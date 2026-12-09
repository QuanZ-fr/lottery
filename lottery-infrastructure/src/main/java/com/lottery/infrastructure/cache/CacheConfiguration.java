package com.lottery.infrastructure.cache;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/** Enables {@code @Cacheable}. Caffeine is configured with {@code spring.cache.*}. */
@Configuration(proxyBeanMethods = false)
@EnableCaching
class CacheConfiguration {}
