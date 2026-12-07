package com.campusscout.limiter.aop;

import com.campusscout.dto.UserDTO;
import com.campusscout.limiter.annotation.RateLimiter;
import com.campusscout.limiter.exception.RateLimitException;
import com.campusscout.utils.UserHolder;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Aspect
@Component
public class RateLimiterAspect {

    private static final DefaultRedisScript<Long> SLIDING_WINDOW = new DefaultRedisScript<>();
    private static final String UNAVAILABLE_MESSAGE = "服务暂时不可用，请稍后再试";

    static {
        SLIDING_WINDOW.setLocation(new ClassPathResource("limiter.lua"));
        SLIDING_WINDOW.setResultType(Long.class);
    }

    private final StringRedisTemplate redis;

    public RateLimiterAspect(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Before("@annotation(com.campusscout.limiter.annotation.RateLimiter) || " +
            "@annotation(com.campusscout.limiter.annotation.RateLimiters)")
    public void checkRateLimits(JoinPoint point) {
        Method method = ((MethodSignature) point.getSignature()).getMethod();
        RateLimiter[] rules = method.getAnnotationsByType(RateLimiter.class);
        String route = method.getDeclaringClass().getName() + "." + method.getName();
        List<String> keys = new ArrayList<>(rules.length);
        List<String> args = new ArrayList<>(1 + rules.length * 2);
        args.add(UUID.randomUUID().toString());

        for (RateLimiter rule : rules) {
            String key = rule.key() + "{" + route + "}:" + scope(rule.type());
            if (rule.window() < 1 || rule.limit() < 1 || keys.contains(key)) {
                throw new IllegalStateException("Invalid rate-limit rule for " + route);
            }

            keys.add(key);
            args.add(Long.toString(rule.window() * 1000L));
            args.add(Integer.toString(rule.limit()));
        }

        Long decision;
        try {
            decision = redis.execute(SLIDING_WINDOW, keys, args.toArray());
        } catch (DataAccessException e) {
            throw new RateLimitException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE, e);
        }

        if (decision == null || decision < 0 || decision > rules.length) {
            throw new RateLimitException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
        }
        if (decision > 0) {
            RateLimiter rule = rules[decision.intValue() - 1];
            throw new RateLimitException(HttpStatus.TOO_MANY_REQUESTS, rule.message());
        }
    }

    private String scope(RateLimiter.LimitType type) {
        switch (type) {
            case USER:
                UserDTO user = UserHolder.getUser();
                if (user == null || user.getId() == null) {
                    throw new RateLimitException(HttpStatus.UNAUTHORIZED, "请先登录");
                }
                return "user:" + user.getId();
            case IP:
                ServletRequestAttributes attributes =
                        (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
                return "ip:" + attributes.getRequest().getRemoteAddr();
            default:
                return "method";
        }
    }
}
