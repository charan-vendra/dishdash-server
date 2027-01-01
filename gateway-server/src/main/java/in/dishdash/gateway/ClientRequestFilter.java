package in.dishdash.gateway;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * First thing for every request: works out who is really calling and gives the request an id. The services are told both
 * (see {@link ServiceHeaders}). On the way back, adds the security headers.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class ClientRequestFilter implements WebFilter {
    /** {@code address} is the client's, as seen by the outermost proxy of ours. */
    record Caller(String requestId, String address, String scheme, String host) {
        static Caller of(ServerWebExchange exchange) {
            return exchange.getAttribute(Caller.class.getName());
        }
    }

    static final String REQUEST_ID = "X-Request-Id";
    private static final Pattern SANE_ID = Pattern.compile("^[\\w-]{8,64}$");

    /** The ones the previous server sent (Helmet's defaults). */
    private static final Map<String, String> SECURITY_HEADERS = Map.ofEntries(
            Map.entry(
                    "Content-Security-Policy",
                    "default-src 'self';base-uri 'self';font-src 'self' https: data:;form-action 'self';"
                            + "frame-ancestors 'self';img-src 'self' data:;object-src 'none';script-src 'self';"
                            + "script-src-attr 'none';style-src 'self' https: 'unsafe-inline';upgrade-insecure-requests"),
            Map.entry("Cross-Origin-Opener-Policy", "same-origin"),
            Map.entry("Origin-Agent-Cluster", "?1"),
            Map.entry("Referrer-Policy", "no-referrer"),
            Map.entry("Strict-Transport-Security", "max-age=31536000; includeSubDomains"),
            Map.entry("X-Content-Type-Options", "nosniff"),
            Map.entry("X-DNS-Prefetch-Control", "off"),
            Map.entry("X-Download-Options", "noopen"),
            Map.entry("X-Frame-Options", "SAMEORIGIN"),
            Map.entry("X-Permitted-Cross-Domain-Policies", "none"),
            Map.entry("X-XSS-Protection", "0"));

    private final GatewayProperties settings;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest in = exchange.getRequest();
        HttpHeaders h = in.getHeaders();
        String offered = h.getFirst(REQUEST_ID);
        String id = offered != null && SANE_ID.matcher(offered).matches()
                ? offered
                : UUID.randomUUID().toString();
        boolean proxied = settings.trustedProxyHops() > 0;
        String scheme = proxied && "https".equalsIgnoreCase(h.getFirst("X-Forwarded-Proto"))
                ? "https"
                : in.getURI().getScheme();
        exchange.getAttributes()
                .put(Caller.class.getName(), new Caller(id, address(in), scheme, h.getFirst(HttpHeaders.HOST)));
        exchange.getResponse().beforeCommit(() -> {
            HttpHeaders r = exchange.getResponse().getHeaders();
            SECURITY_HEADERS.forEach(r::set);
            // Pictures may be shown by other sites; media-service says so itself.
            if (!r.containsHeader("Cross-Origin-Resource-Policy")) r.set("Cross-Origin-Resource-Policy", "same-origin");
            r.set(REQUEST_ID, id);
            return Mono.empty();
        });
        return chain.filter(exchange);
    }

    /** Each proxy adds the address it saw to the end, so with n of ours the caller is n-th from the right. */
    private String address(ServerHttpRequest in) {
        List<String> seen = in.getHeaders().getOrDefault("X-Forwarded-For", List.of()).stream()
                .flatMap(v -> Stream.of(v.split(",")))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        int hops = settings.trustedProxyHops();
        if (hops > 0 && seen.size() >= hops) return seen.get(seen.size() - hops);
        InetSocketAddress remote = in.getRemoteAddress();
        return remote == null || remote.getAddress() == null ? "unknown" : remote.getAddress().getHostAddress();
    }
}
