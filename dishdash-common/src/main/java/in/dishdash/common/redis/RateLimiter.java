package in.dishdash.common.redis;

import lombok.RequiredArgsConstructor;
import in.dishdash.common.error.AppException;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** Fixed-window counter in Redis, so a limit holds across every replica of a service. */
@RequiredArgsConstructor
public class RateLimiter {
    private static final DefaultRedisScript<Long> HIT = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]) if n == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end return n",
            Long.class);
    private final StringRedisTemplate redis;


    /** True if this hit is within {@code limit} for the window. */
    public boolean allow(String key, int limit, int windowSeconds) {
        Long count = redis.execute(HIT, List.of("rl:" + key), String.valueOf(windowSeconds));
        return count != null && count <= limit;
    }

    public void enforce(String key, int limit, int windowSeconds) {
        if (!allow(key, limit, windowSeconds)) throw AppException.tooManyRequests();
    }
}
