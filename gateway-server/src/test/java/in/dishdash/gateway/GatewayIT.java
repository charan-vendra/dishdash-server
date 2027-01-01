package in.dishdash.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The gateway with Redis and a stand-in for each service that answers with its own name. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.cloud.config.enabled=false",
            "eureka.client.enabled=false",
            "management.server.port=0",
            "dishdash.gateway.cors-origins=https://admin.example.com",
            "dishdash.gateway.trusted-proxy-hops=1",
            "dishdash.gateway.rate-per-second=5",
            "dishdash.gateway.rate-burst=20"
        })
class GatewayIT {
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    static final Map<String, WireMockServer> SERVICES = new HashMap<>();
    /** Registered, but nobody listens there. */
    static final String DOWN = "audit-service";

    static {
        REDIS.start();
        for (String name : Routes.SERVICES.keySet()) {
            WireMockServer s = new WireMockServer(options().dynamicPort());
            s.start();
            SERVICES.put(name, s);
        }
        SERVICES.get(DOWN).stop();
    }

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry r) {
        r.add("spring.data.redis.url", () -> "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
        SERVICES.forEach((name, s) -> {
            String uri = name.equals(DOWN) ? "http://localhost:1" : s.baseUrl();
            r.add("spring.cloud.discovery.client.simple.instances." + name + "[0].uri", () -> uri);
        });
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    final HttpClient http = HttpClient.newHttpClient();
    static int caller;

    /** A different caller for each test, so that they do not use up each other's allowance. */
    String address;

    @BeforeEach
    void answer() {
        address = "203.0.113." + ++caller;
        SERVICES.forEach((name, s) -> {
            if (name.equals(DOWN)) return;
            s.resetAll();
            s.stubFor(any(anyUrl()).willReturn(aResponse()
                    .withHeader("X-Frame-Options", "DENY")
                    .withHeader("X-Request-Id", "from-the-service")
                    .withBody(name)));
        });
    }

    HttpResponse<String> send(String method, String path, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (!List.of(headers).contains("X-Forwarded-For")) b.header("X-Forwarded-For", address);
        if (headers.length > 0) b.headers(headers);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String path, String... headers) throws Exception {
        return send("GET", path, headers);
    }

    static String header(HttpResponse<?> r, String name) {
        assertThat(r.headers().allValues(name)).as(name).hasSizeLessThanOrEqualTo(1);
        return r.headers().firstValue(name).orElse(null);
    }

    LoggedRequest received(String service) {
        return SERVICES.get(service).findAll(anyRequestedFor(anyUrl())).getLast();
    }

    void refused(HttpResponse<String> r, int status, String code, String message) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        JsonNode e = json.readTree(r.body()).path("error");
        assertThat(e.path("code").asString()).isEqualTo(code);
        assertThat(e.path("message").asString()).isEqualTo(message);
        assertThat(e.path("requestId").asString()).isEqualTo(header(r, "X-Request-Id"));
    }

    // ── routing

    @Test
    void sendsEachPathToItsService() throws Exception {
        Map<String, String> expected = new HashMap<>();
        expected.put("/api/v1/auth/otp/request", "identity-service");
        expected.put("/api/v1/admin/auth/login", "identity-service");
        expected.put("/api/v1/restaurant/profile", "restaurant-service");
        expected.put("/api/v1/restaurant/orders", "order-service");
        expected.put("/api/v1/restaurant/orders/1/accept", "order-service");
        expected.put("/api/v1/restaurant/payouts/summary", "payout-service");
        expected.put("/api/v1/delivery/payouts/summary", "payout-service");
        expected.put("/api/v1/delivery/jobs", "delivery-service");
        expected.put("/api/v1/payments/webhook", "payment-service");
        expected.put("/api/v1/payouts/webhook", "payout-service");
        expected.put("/api/v1/admin/ops/live", "order-service");
        expected.put("/files/menu-image/a.jpg", "media-service");
        for (var e : expected.entrySet()) assertThat(get(e.getKey()).body()).as(e.getKey()).isEqualTo(e.getValue());
    }

    @Test
    void everyDocumentedPathHasARoute() throws Exception {
        JsonNode paths = json.readTree(new ClassPathResource("docs/openapi.json").getInputStream()).path("paths");
        assertThat(paths.size()).isGreaterThan(80);
        List<String> prefixes = Routes.SERVICES.values().stream()
                .flatMap(java.util.Arrays::stream)
                .map(p -> p.replace("/**", ""))
                .toList();
        assertThat(paths.propertyNames().stream().filter(p -> !p.startsWith("/health/")))
                .allMatch(p -> prefixes.stream().anyMatch(x -> p.equals(x) || p.startsWith(x + "/")));
    }

    @Test
    void nothingElseCanBeReached() throws Exception {
        for (String path : List.of("/internal/users/1", "/actuator", "/actuator/prometheus", "/api/v1/nope", "/"))
            refused(get(path), 404, "NOT_FOUND", "Cannot GET " + path);
    }

    // ── what the services are told

    @Test
    void tellsTheServicesWhoIsReallyCalling() throws Exception {
        get("/api/v1/orders", "X-Forwarded-For", "6.6.6.6, 198.51.100.7", "X-Forwarded-Proto", "https",
                "X-Internal-Token", "forged", "X-Request-Id", "my-request-1", "Authorization", "Bearer t");
        LoggedRequest r = received("order-service");
        assertThat(r.header("X-Forwarded-For").values()).as("what our proxy saw").containsExactly("198.51.100.7");
        assertThat(r.getHeader("X-Forwarded-Proto")).isEqualTo("https");
        assertThat(r.getHeader("X-Forwarded-Host")).isEqualTo("localhost:" + port);
        assertThat(r.getHeader("X-Request-Id")).isEqualTo("my-request-1");
        assertThat(r.getHeader("Authorization")).isEqualTo("Bearer t");
        assertThat(r.containsHeader("X-Internal-Token")).isFalse();
    }

    @Test
    void addsTheSecurityHeadersOnce() throws Exception {
        HttpResponse<String> r = get("/api/v1/orders", "X-Request-Id", "bad id!");
        assertThat(header(r, "X-Request-Id")).matches("[0-9a-f-]{36}");
        assertThat(header(r, "X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(header(r, "Content-Security-Policy")).startsWith("default-src 'self'");
        assertThat(header(r, "Strict-Transport-Security")).contains("max-age=31536000");
        assertThat(header(r, "Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
        SERVICES.get("media-service").stubFor(any(anyUrl()).willReturn(
                aResponse().withHeader("Cross-Origin-Resource-Policy", "cross-origin")));
        assertThat(header(get("/files/menu-image/a.jpg"), "Cross-Origin-Resource-Policy")).isEqualTo("cross-origin");
    }

    // ── browsers

    @Test
    void onlyTheDashboardMayCallFromABrowser() throws Exception {
        String[] preflight = {"Access-Control-Request-Method", "POST", "Access-Control-Request-Headers", "authorization"};
        HttpResponse<String> ok = send("OPTIONS", "/api/v1/orders", with("https://admin.example.com", preflight));
        assertThat(ok.statusCode()).isEqualTo(204);
        assertThat(header(ok, "Access-Control-Allow-Origin")).isEqualTo("https://admin.example.com");
        assertThat(header(ok, "Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(header(ok, "Access-Control-Allow-Headers")).containsIgnoringCase("authorization");
        HttpResponse<String> no = send("OPTIONS", "/api/v1/orders", with("https://evil.example.com", preflight));
        assertThat(header(no, "Access-Control-Allow-Origin")).isNull();
        HttpResponse<String> plain = get("/api/v1/orders", "Origin", "https://evil.example.com");
        assertThat(plain.statusCode()).as("answered, but no browser will show it").isEqualTo(200);
        assertThat(header(plain, "Access-Control-Allow-Origin")).isNull();
        assertThat(header(get("/api/v1/orders", "Origin", "https://admin.example.com"), "Access-Control-Allow-Origin"))
                .isEqualTo("https://admin.example.com");
    }

    static String[] with(String origin, String... more) {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of("Origin", origin), java.util.Arrays.stream(more))
                .toArray(String[]::new);
    }

    // ── limits and failures

    @Test
    void limitsOneCallerWithoutAffectingAnother() throws Exception {
        List<Integer> statuses = IntStream.range(0, 40).mapToObj(i -> {
                    try {
                        return get("/api/v1/orders").statusCode();
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                })
                .toList();
        assertThat(statuses.subList(0, 20)).containsOnly(200);
        assertThat(statuses).contains(429);
        HttpResponse<String> r = get("/api/v1/orders");
        for (int i = 0; r.statusCode() != 429 && i < 20; i++) r = get("/api/v1/orders");
        refused(r, 429, "RATE_LIMITED", "Too many requests, try again later");
        assertThat(get("/api/v1/orders", "X-Forwarded-For", "192.0.2.99").statusCode()).isEqualTo(200);
    }

    @Test
    void aServiceThatIsDownIs503AndItsOwnErrorsPassThrough() throws Exception {
        refused(get("/api/v1/admin/audit-logs"), 503, "SERVICE_UNAVAILABLE",
                "The service is busy, please try again in a moment");
        SERVICES.get("order-service").stubFor(any(urlPathEqualTo("/api/v1/orders/1"))
                .willReturn(aResponse().withStatus(404).withBody("{\"error\":{\"code\":\"ORDER_NOT_FOUND\"}}")));
        HttpResponse<String> r = get("/api/v1/orders/1");
        assertThat(r.statusCode()).isEqualTo(404);
        assertThat(r.body()).contains("ORDER_NOT_FOUND");
    }

    // ── its own pages

    @Test
    void healthAndDocs() throws Exception {
        assertThat(get("/health/live").body()).isEqualTo("{\"status\":\"ok\"}");
        assertThat(get("/health/ready").body()).isEqualTo("{\"status\":\"ok\",\"checks\":{\"redis\":\"up\"}}");
        HttpResponse<String> docs = get("/docs");
        assertThat(header(docs, "Content-Type")).startsWith("text/html");
        for (String asset : List.of("/docs/init.js", "/docs/ui/swagger-ui.css", "/docs/ui/swagger-ui-bundle.js"))
            assertThat(get(asset).statusCode()).as(asset).isEqualTo(200);
        assertThat(json.readTree(get("/docs-json").body()).path("info").path("title").asString()).isEqualTo("DishDash API");
    }
}
