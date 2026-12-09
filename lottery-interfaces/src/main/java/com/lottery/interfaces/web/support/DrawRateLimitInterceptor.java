package com.lottery.interfaces.web.support;

import com.lottery.infrastructure.cache.RedisRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Limits draws per user across all instances, against scripts that hammer the draw endpoint. Runs after
 * authentication, so the key is the token subject. Over the limit the answer is 429 with {@code Retry-After}.
 */
public class DrawRateLimitInterceptor implements HandlerInterceptor {

    private final RedisRateLimiter limiter;
    private final RateLimitProperties properties;

    public DrawRateLimitInterceptor(RedisRateLimiter limiter, RateLimitProperties properties) {
        this.limiter = limiter;
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        if (!properties.enabled() || user == null || !"POST".equals(request.getMethod())) {
            return true;
        }
        if (limiter.tryAcquire("draw:" + user.getName(), properties.draws(), properties.window())) {
            return true;
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(
                HttpHeaders.RETRY_AFTER,
                String.valueOf(Math.max(1, properties.window().toSeconds())));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("""
                {"type":"about:blank","title":"Too Many Requests","status":429,\
                "detail":"Too many draws, try again later","code":"RATE_LIMITED"}""");
        return false;
    }
}
