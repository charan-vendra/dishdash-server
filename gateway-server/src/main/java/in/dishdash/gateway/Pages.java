package in.dishdash.gateway;

import static org.springframework.web.reactive.function.server.RequestPredicates.GET;
import static org.springframework.web.reactive.function.server.RouterFunctions.route;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.HandlerFunction;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

/** What the gateway answers itself: health, and the API documentation (/docs, /docs-json). */
@Configuration
public class Pages {
    @Bean
    RouterFunction<ServerResponse> health(ReactiveStringRedisTemplate redis) {
        return route(GET("/health/live"), r -> ServerResponse.ok().bodyValue(Map.of("status", "ok")))
                .andRoute(GET("/health/ready"), r -> redis.execute(c -> c.ping())
                        .next()
                        .map("PONG"::equals)
                        .timeout(Duration.ofSeconds(2))
                        .onErrorReturn(false)
                        .defaultIfEmpty(false)
                        .flatMap(Pages::ready));
    }

    private static Mono<ServerResponse> ready(boolean redis) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", redis ? "ok" : "unavailable");
        body.put("checks", Map.of("redis", redis ? "up" : "down"));
        return ServerResponse.status(redis ? 200 : 503).bodyValue(body);
    }

    @Bean
    RouterFunction<ServerResponse> docs(GatewayProperties p) {
        if (!p.docs()) return request -> Mono.empty();
        return route(GET("/docs"), file("index.html", MediaType.TEXT_HTML))
                .andRoute(GET("/docs/init.js"), file("init.js", MediaType.valueOf("text/javascript")))
                .andRoute(GET("/docs-json"), file("openapi.json", MediaType.APPLICATION_JSON))
                .and(RouterFunctions.resources(
                        "/docs/ui/**",
                        new ClassPathResource(
                                "META-INF/resources/webjars/swagger-ui/" + p.swaggerUiVersion() + "/")));
    }

    private static HandlerFunction<ServerResponse> file(String name, MediaType type) {
        return r -> ServerResponse.ok().contentType(type).bodyValue(new ClassPathResource("docs/" + name));
    }
}
