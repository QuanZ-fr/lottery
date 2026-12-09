package com.lottery.infrastructure.sharding;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Routes a mapper call by a user id found in its arguments, unless the caller already set a route.
 * The value is the String argument itself or the field named {@link #key()} on an argument object.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ShardBy {

    String key() default "uId";
}
