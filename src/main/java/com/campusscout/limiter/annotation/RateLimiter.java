package com.campusscout.limiter.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Repeatable(RateLimiters.class)
public @interface RateLimiter {

    String key() default "rate_limit:";

    int window() default 10;

    int limit() default 20;

    String message() default "请求过于频繁，请稍后再试";

    LimitType type() default LimitType.METHOD;

    enum LimitType {
        METHOD,
        USER,
        IP
    }
}
