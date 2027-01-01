package in.dishdash.gateway;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/** What the gateway itself has to refuse looks like every other DishDash error: {error:{code,message,requestId}}. */
@Slf4j
@Component
@Order(-2) // before Spring Boot's own page
@RequiredArgsConstructor
public class Errors implements ErrorWebExceptionHandler {
    private final JsonMapper json;

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable e) {
        ServerHttpResponse res = exchange.getResponse();
        if (res.isCommitted()) return Mono.error(e);
        ServerHttpRequest req = exchange.getRequest();
        int status = status(e);
        if (status >= 500) log.error("{} {} failed: {}", req.getMethod(), req.getPath(), e.toString());
        return switch (status) {
            case 404 -> write(exchange, 404, "NOT_FOUND", "Cannot " + req.getMethod() + " " + req.getPath());
            case 429 -> write(exchange, 429, "RATE_LIMITED", "Too many requests, try again later");
            case 503 -> write(
                    exchange, 503, "SERVICE_UNAVAILABLE", "The service is busy, please try again in a moment");
            case 500 -> write(exchange, 500, "INTERNAL_ERROR", "Internal server error");
            default -> write(exchange, status, "HTTP_ERROR", "The request could not be handled");
        };
    }

    private static int status(Throwable e) {
        if (e instanceof CallNotPermittedException || e instanceof IOException || e instanceof TimeoutException)
            return 503;
        HttpStatusCode s = e instanceof ErrorResponse r
                ? r.getStatusCode()
                : e instanceof HttpStatusCodeException h ? h.getStatusCode() : HttpStatus.INTERNAL_SERVER_ERROR;
        // A service that did not answer in time is, to the app, the same as one that is not there.
        return s.value() == 502 || s.value() == 504 ? 503 : s.value();
    }

    private Mono<Void> write(ServerWebExchange exchange, int status, String code, String message) {
        Map<String, String> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        error.put("requestId", ClientRequestFilter.Caller.of(exchange).requestId());
        ServerHttpResponse res = exchange.getResponse();
        res.setStatusCode(HttpStatusCode.valueOf(status));
        res.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return res.writeWith(Mono.fromSupplier(
                () -> res.bufferFactory().wrap(json.writeValueAsBytes(Map.of("error", error)))));
    }
}
