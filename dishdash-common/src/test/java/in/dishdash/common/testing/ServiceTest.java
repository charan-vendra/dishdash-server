package in.dishdash.common.testing;

import in.dishdash.common.auth.InternalTokens;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole service with a real PostgreSQL and Redis. Kafka is not needed: what the service says is read from its outbox,
 * and what it hears is put in its inbox. Each test starts with empty tables.
 */
@SpringBootTest(
        properties = {
            "spring.cloud.config.enabled=false",
            "spring.cloud.bus.enabled=false",
            "spring.cloud.stream.function.autodetect=false",
            "spring.cloud.function.definition=",
            "eureka.client.enabled=false",
            "dishdash.events.auto-start=false",
            "spring.task.scheduling.enabled=false",
            "management.tracing.export.enabled=false"
        })
@AutoConfigureMockMvc
@Import(ServiceTest.Beans.class)
public abstract class ServiceTest {
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        // One of each for the whole test run; Testcontainers removes them when the JVM ends.
        org.testcontainers.lifecycle.Startables.deepStart(POSTGRES, REDIS).join();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        r.add("spring.data.redis.url", () -> "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired
    protected JdbcClient db;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected JsonMapper json;

    @Autowired
    private StringRedisTemplate redis;

    protected Api api;

    @Autowired
    void api(MockMvc mvc, InternalTokens tokens) {
        api = new Api(mvc, json, tokens, Map.of());
    }

    /** Tables whose rows are part of the installation, for example "identity.roles". */
    protected List<String> keepTables() {
        return List.of();
    }

    @BeforeEach
    void cleanSlate() {
        clock.reset();
        flushRedis();
        List<String> tables = db
                .sql("""
                        SELECT schemaname || '.' || tablename FROM pg_tables
                        WHERE schemaname NOT IN ('pg_catalog', 'information_schema') AND tablename <> 'flyway_schema_history'""")
                .query(String.class)
                .list()
                .stream()
                .filter(t -> !keepTables().contains(t))
                .toList();
        // Not CASCADE: that would empty the kept tables too.
        db.sql("TRUNCATE " + String.join(", ", tables)).update();
    }

    protected void flushRedis() {
        try (var c = redis.getRequiredConnectionFactory().getConnection()) {
            c.serverCommands().flushDb();
        }
    }

    /** Events waiting to be published, oldest first. */
    protected List<JsonNode> published(String type) {
        return db.sql("SELECT payload::text FROM shared.outbox_events WHERE type = :t ORDER BY seq")
                .param("t", type)
                .query(String.class)
                .list()
                .stream()
                .map(json::readTree)
                .toList();
    }

    protected List<JsonNode> audited(String actionPrefix) {
        return published("audit.recorded").stream()
                .filter(e -> e.path("action").asString("").startsWith(actionPrefix))
                .toList();
    }

    protected long count(String table) {
        return db.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    /** Runs them at the same moment and returns every answer. */
    @SafeVarargs
    protected static <T> List<T> together(Callable<T>... calls) {
        try (ExecutorService pool = Executors.newFixedThreadPool(calls.length)) {
            List<Future<T>> running = java.util.Arrays.stream(calls).map(pool::submit).toList();
            List<T> out = new java.util.ArrayList<>();
            for (Future<T> f : running) out.add(f.get());
            return out;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
