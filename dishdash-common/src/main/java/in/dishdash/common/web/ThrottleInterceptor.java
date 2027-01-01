package in.dishdash.common.web;

import in.dishdash.common.auth.Throttle;
import in.dishdash.common.error.AppException;
import in.dishdash.common.redis.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** Requests per minute, per route and client address. */
@RequiredArgsConstructor
public class ThrottleInterceptor implements HandlerInterceptor {
    private static final int DEFAULT_PER_MINUTE = 120;
    private final RateLimiter limiter;

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if (!(handler instanceof HandlerMethod method)) return true;
        Throttle t = method.getMethodAnnotation(Throttle.class);
        String key = "throttle:" + method.getBeanType().getSimpleName() + "."
                + method.getMethod().getName() + ":" + req.getRemoteAddr();
        if (!limiter.allow(key, t == null ? DEFAULT_PER_MINUTE : t.value(), 60)) throw AppException.tooManyRequests();
        return true;
    }
}
