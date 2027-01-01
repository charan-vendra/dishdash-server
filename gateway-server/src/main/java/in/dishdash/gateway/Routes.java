package in.dishdash.gateway;

import java.net.ConnectException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.GatewayFilterSpec;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.route.builder.UriSpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;

/**
 * Which service answers which path. Only what is listed here can be reached from outside; /internal/** and the actuators of
 * the services are not.
 */
@Configuration
public class Routes {
    private static final String API = "/api/v1";

    /** In order: the first match wins, so the specific paths come before restaurant-service and delivery-service. */
    static final Map<String, String[]> SERVICES = new LinkedHashMap<>();

    static {
        service("payout-service", "/restaurant/payouts", "/delivery/payouts", "/payouts", "/admin/payouts");
        service("order-service", "/restaurant/orders", "/orders", "/admin/orders", "/admin/ops");
        service("payment-service", "/payments", "/admin/payments");
        service("identity-service", "/auth", "/admin/auth", "/admin/customers", "/admin/staff", "/admin/roles");
        service("restaurant-service", "/discovery", "/restaurant", "/admin/restaurants");
        service("delivery-service", "/delivery", "/tracking", "/admin/delivery-partners");
        service("notification-service", "/devices");
        service("media-service", "/uploads");
        service("audit-service", "/admin/audit-logs");
    }

    private static void service(String name, String... prefixes) {
        SERVICES.put(
                name, java.util.Arrays.stream(prefixes).map(p -> API + p + "/**").toArray(String[]::new));
    }

    @Bean
    RouteLocator services(
            RouteLocatorBuilder builder, GatewayProperties p, RedisRateLimiter limiter, KeyResolver clientAddress) {
        RouteLocatorBuilder.Builder routes = builder.routes();
        SERVICES.forEach((name, paths) -> routes.route(
                name, r -> r.path(paths).filters(f -> toService(f, name, limiter, clientAddress)).uri("lb://" + name)));
        return routes.route("files", r -> r.path("/files/**")
                        .filters(f -> toService(f, "media-service", limiter, clientAddress))
                        .uri("lb://media-service"))
                // A connection that stays open: no time limit and no circuit breaker.
                .route("realtime", r -> r.path("/socket.io/**").uri(p.realtimeUrl()))
                .build();
    }

    private static UriSpec toService(
            GatewayFilterSpec f, String name, RedisRateLimiter limiter, KeyResolver clientAddress) {
        return f.requestRateLimiter(c -> c.setRateLimiter(limiter).setKeyResolver(clientAddress))
                .circuitBreaker(c -> c.setName(name))
                // Only when the connection was refused (a replica just stopped), so nothing can happen twice.
                .retry(c -> c.setRetries(2)
                        .setMethods(HttpMethod.GET)
                        .setSeries()
                        .setExceptions(ConnectException.class)
                        .setBackoff(Duration.ofMillis(50), Duration.ofMillis(500), 2));
    }

    /** Counted in Redis, so all gateway replicas share the count. If Redis is down, requests are let through. */
    @Bean
    RedisRateLimiter rateLimiter(GatewayProperties p) {
        RedisRateLimiter limiter = new RedisRateLimiter(p.ratePerSecond(), p.rateBurst());
        limiter.setIncludeHeaders(false);
        return limiter;
    }

    @Bean
    KeyResolver clientAddress() {
        return exchange -> Mono.just(ClientRequestFilter.Caller.of(exchange).address());
    }
}
