package in.dishdash.gateway;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsProcessor;
import org.springframework.web.cors.reactive.CorsUtils;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.DefaultCorsProcessor;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;

/** Lets the admin dashboard's origin call the API from a browser. Without CORS_ORIGINS no other site can. */
@Configuration
@ConditionalOnExpression("!'${dishdash.gateway.cors-origins:}'.isBlank()")
public class Cors {
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 20)
    WebFilter corsFilter(GatewayProperties p) {
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOrigins(p.corsOrigins());
        c.setAllowCredentials(true);
        c.setAllowedMethods(List.of("GET", "HEAD", "PUT", "PATCH", "POST", "DELETE"));
        c.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-Request-Id"));
        c.setMaxAge(Duration.ofSeconds(5));
        return new CorsWebFilter(exchange -> c, new Lenient());
    }

    /**
     * Spring answers 403 to an origin that is not on the list. The browser already blocks those by itself, and the phones'
     * WebSocket sends an Origin too, so here such a request simply gets no CORS headers, as before.
     */
    private static class Lenient implements CorsProcessor {
        private final CorsProcessor standard = new DefaultCorsProcessor();

        @Override
        public boolean process(CorsConfiguration c, ServerWebExchange exchange) {
            boolean preflight = CorsUtils.isPreFlightRequest(exchange.getRequest());
            if (preflight) exchange.getResponse().setStatusCode(HttpStatus.NO_CONTENT);
            String origin = exchange.getRequest().getHeaders().getOrigin();
            if (origin != null && c.checkOrigin(origin) == null) {
                exchange.getResponse().getHeaders().add(HttpHeaders.VARY, HttpHeaders.ORIGIN);
                return !preflight;
            }
            return standard.process(c, exchange);
        }
    }
}
