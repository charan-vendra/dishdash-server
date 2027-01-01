package in.dishdash.gateway;

import in.dishdash.gateway.ClientRequestFilter.Caller;
import java.util.List;
import org.springframework.cloud.gateway.filter.headers.HttpHeadersFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

/**
 * The headers a service receives. Nothing a client claims about itself gets through: only what {@link ClientRequestFilter}
 * worked out. Runs last, because the gateway's own filters remove every X-Forwarded-* header.
 */
@Component
public class ServiceHeaders implements HttpHeadersFilter, Ordered {
    private static final List<String> OURS_ONLY = List.of(
            "X-Internal-Token", "Forwarded", "X-Forwarded-For", "X-Forwarded-Proto", "X-Forwarded-Host",
            "X-Forwarded-Port", "X-Forwarded-Prefix", "X-Forwarded-Ssl");

    @Override
    public HttpHeaders filter(HttpHeaders input, ServerWebExchange exchange) {
        Caller caller = Caller.of(exchange);
        HttpHeaders out = new HttpHeaders();
        out.addAll(input);
        OURS_ONLY.forEach(out::remove);
        out.set(ClientRequestFilter.REQUEST_ID, caller.requestId());
        out.set("X-Forwarded-For", caller.address());
        out.set("X-Forwarded-Proto", caller.scheme());
        if (caller.host() != null) out.set("X-Forwarded-Host", caller.host());
        return out;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
