package com.lottery.infrastructure.sharding;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a MyBatis mapper whose table is split inside each user database
 * ({@code user_strategy_export} becomes {@code user_strategy_export_003}).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ShardedTable {
    String value();
}
