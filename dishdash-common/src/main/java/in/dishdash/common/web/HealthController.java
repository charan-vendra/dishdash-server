package in.dishdash.common.web;

import lombok.RequiredArgsConstructor;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Liveness checks nothing (a database blip must not restart the service); readiness checks what it depends on. */
@RestController
@RequestMapping("/health")
@RequiredArgsConstructor
public class HealthController {
    private final ObjectProvider<DataSource> db;
    private final StringRedisTemplate redis;


    @GetMapping("/live")
    Map<String, String> live() {
        return Map.of("status", "ok");
    }

    @GetMapping("/ready")
    ResponseEntity<Map<String, Object>> ready() {
        Map<String, String> checks = new LinkedHashMap<>();
        DataSource source = db.getIfAvailable();
        if (source != null)
            checks.put("database", check(() -> {
                try (var c = source.getConnection()) {
                    return c.isValid(2);
                }
            }));
        checks.put("redis", check(() -> redis.execute((org.springframework.data.redis.core.RedisCallback<Boolean>)
                c -> "PONG".equals(c.ping()))));
        boolean ok = checks.values().stream().allMatch("up"::equals);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", ok ? "ok" : "unavailable");
        body.put("checks", checks);
        return ResponseEntity.status(ok ? 200 : 503).body(body);
    }

    private static String check(Callable<Boolean> probe) {
        try {
            boolean up = CompletableFuture.supplyAsync(() -> {
                        try {
                            return Boolean.TRUE.equals(probe.call());
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .get(2, TimeUnit.SECONDS);
            return up ? "up" : "down";
        } catch (Exception e) {
            return "down";
        }
    }
}
