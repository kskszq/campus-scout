package com.campusscout.limiter;

import com.campusscout.dto.UserDTO;
import com.campusscout.limiter.annotation.RateLimiter;
import com.campusscout.limiter.aop.RateLimiterAspect;
import com.campusscout.limiter.exception.RateLimitException;
import com.campusscout.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RateLimiterAspectTest {

    private final StubRedis redis = new StubRedis();
    private final SampleController target = new SampleController();
    private final SampleController proxy = createProxy();

    @AfterEach
    void clearRequestState() {
        UserHolder.removeUser();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void submitsUserAndGlobalQuotasTogether() {
        UserDTO user = new UserDTO();
        user.setId(42L);
        UserHolder.saveUser(user);

        proxy.reserve();
        assertEquals(1, target.reservations);
        String route = "rate_limit:{" + SampleController.class.getName() + ".reserve}:";
        assertEquals(Arrays.asList(route + "user:42", route + "method"), redis.keys);
        assertEquals(Arrays.asList("10000", "5", "1000", "100"),
                Arrays.asList(redis.args).subList(1, 5));

        Object firstMember = redis.args[0];
        proxy.reserve();
        assertNotEquals(firstMember, redis.args[0]);
    }

    @Test
    void rejectsBeforeCallingTargetAndUsesTheExceededQuotaMessage() {
        UserDTO user = new UserDTO();
        user.setId(42L);
        UserHolder.saveUser(user);
        redis.decision = 2L;

        RateLimitException denied = assertThrows(RateLimitException.class, proxy::reserve);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("global quota exceeded", denied.getMessage());
        assertEquals(0, target.reservations);
    }

    @Test
    void usesServletRemoteAddressForIpQuota() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.9");
        request.addHeader("X-Forwarded-For", "203.0.113.8");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        proxy.shop();
        assertEquals(Collections.singletonList(
                "rate_limit:{" + SampleController.class.getName() + ".shop}:ip:203.0.113.9"),
                redis.keys);
    }

    @Test
    void failsClosedWhenRedisDoesNotReturnADecision() {
        UserDTO user = new UserDTO();
        user.setId(42L);
        UserHolder.saveUser(user);
        redis.decision = null;

        RateLimitException denied = assertThrows(RateLimitException.class, proxy::reserve);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, denied.getStatus());
        assertEquals(0, target.reservations);
    }

    private SampleController createProxy() {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(new RateLimiterAspect(redis));
        return factory.getProxy();
    }

    static class SampleController {

        private int reservations;

        @RateLimiter(type = RateLimiter.LimitType.USER, window = 10, limit = 5)
        @RateLimiter(window = 1, limit = 100, message = "global quota exceeded")
        public void reserve() {
            reservations++;
        }

        @RateLimiter(type = RateLimiter.LimitType.IP, window = 10, limit = 30)
        public void shop() {
        }
    }

    private static class StubRedis extends StringRedisTemplate {

        private Long decision = 0L;
        private List<String> keys;
        private Object[] args;

        @Override
        public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
            this.keys = keys;
            this.args = args;
            return script.getResultType().cast(decision);
        }
    }
}
