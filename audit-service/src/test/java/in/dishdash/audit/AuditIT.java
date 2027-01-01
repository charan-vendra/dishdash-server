package in.dishdash.audit;

import static in.dishdash.common.audit.AuditEntry.fields;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.events.EventPurge;
import in.dishdash.common.events.Inbox;
import in.dishdash.common.events.OnDomainEvent;
import in.dishdash.common.events.StoredEvent;
import in.dishdash.common.testing.Events;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import in.dishdash.common.web.RequestContext;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Import({TestAuth.class, AuditIT.Extra.class})
class AuditIT extends ServiceTest {
    private static final String URL = "/api/v1/admin/audit-logs";

    /** A handler that fails until told otherwise, to see how the inbox copes. */
    static class Flaky {
        // Static because the bean is a proxy, which has fields of its own.
        static boolean broken = true;
        static int calls;

        @Transactional
        @OnDomainEvent("test.thing.happened")
        public void on(StoredEvent e) {
            calls++;
            if (broken) throw new IllegalStateException("not yet");
        }
    }

    static class Steady {
        static int calls;

        @OnDomainEvent("test.thing.happened")
        public void on(StoredEvent e) {
            calls++;
        }
    }

    @TestConfiguration
    static class Extra {
        @Bean
        Flaky flaky() {
            return new Flaky();
        }

        @Bean
        Steady steady() {
            return new Steady();
        }
    }

    @Autowired
    Inbox inbox;

    @Autowired
    EventPurge purge;

    Events events;
    String root;

    @BeforeEach
    void setUp() {
        events = new Events(inbox);
        root = TestAuth.admin("SUPER_ADMIN");
    }

    private void record(AuditEntry e) {
        events.deliver("audit.recorded", "x", e.toPayload());
    }

    @Test
    void storesFiltersAndPages() {
        UUID admin = UUID.randomUUID();
        RequestContext ctx = new RequestContext("1.2.3.4", "browser", "req-1");
        record(AuditEntry.admin(admin, "admin.login", ctx));
        record(AuditEntry.admin(admin, "restaurant.approved", ctx)
                .target("restaurant", "r1")
                .before(fields("status", "PENDING_REVIEW"))
                .after(fields("status", "ACTIVE", "reason", null)));
        record(AuditEntry.of("ANONYMOUS", null, "admin.login.failed", ctx));

        JsonNode all = api.as(root).get(URL + "?pageSize=2").expect(200).json();
        assertThat(all.path("total").asInt()).isEqualTo(3);
        assertThat(all.path("items").size()).isEqualTo(2);
        JsonNode anonymous = all.path("items").get(0);
        assertThat(anonymous.path("actorId").isNull()).isTrue();
        assertThat(anonymous.has("before")).isFalse();

        JsonNode one = api.as(root)
                .get(URL + "?action=restaurant.approved&actorId=" + admin + "&targetId=r1&from=2026-01-01T00:00:00.000Z")
                .expect(200)
                .json()
                .path("items")
                .get(0);
        assertThat(one.path("after").path("status").asString()).isEqualTo("ACTIVE");
        assertThat(one.path("after").has("reason")).isTrue();
        assertThat(one.path("requestId").asString()).isEqualTo("req-1");
        assertThat(one.path("createdAt").asString()).matches("^\\d{4}-.*\\.\\d{3}Z$");
        api.as(root).get(URL + "?pageSize=1000").expect(400, "VALIDATION_ERROR");
    }

    @Test
    void theSameEventTwiceIsOneRow() {
        StoredEvent e = Events.event("identity.user.registered", UUID.randomUUID(), Map.of("userType", "CUSTOMER"));
        events.deliver(e);
        events.deliver(e);
        JsonNode r = api.as(root).get(URL + "?action=user.registered").expect(200).json();
        assertThat(r.path("total").asInt()).isEqualTo(1);
        assertThat(r.path("items").get(0).path("actorType").asString()).isEqualTo("SYSTEM");
    }

    @Test
    void needsPermission() {
        api.get(URL).expect(401);
        api.as(TestAuth.token(UUID.randomUUID(), UserType.CUSTOMER)).get(URL).expect(403, "FORBIDDEN");
        api.as(TestAuth.admin("OPERATIONS_ADMIN")).get(URL).expect(403, "MISSING_PERMISSION");
    }

    @Test
    void cannotBeChangedEvenInTheDatabase() {
        record(AuditEntry.of("SYSTEM", null, "x", RequestContext.NONE));
        assertThatThrownBy(() -> db.sql("UPDATE audit.audit_logs SET action = 'tampered'").update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> db.sql("DELETE FROM audit.audit_logs").update()).hasMessageContaining("append-only");
    }

    /** Shared behaviour, tested here because this service has an inbox: retries with growing waits, then parks. */
    @Test
    void aFailedHandlerIsRetriedAloneAndFinallyParked() {
        Flaky.broken = true;
        Flaky.calls = Steady.calls = 0;
        events.deliver("test.thing.happened", "t1", Map.of());
        assertThat(Flaky.calls).isEqualTo(1);
        assertThat(Steady.calls).isEqualTo(1);
        assertThat(events.tick()).as("not due yet").isZero();

        clock.advance(Duration.ofSeconds(11));
        events.tick();
        assertThat(Flaky.calls).isEqualTo(2);
        assertThat(Steady.calls).as("the one that succeeded is not repeated").isEqualTo(1);

        for (int i = 0; i < 12; i++) {
            clock.advance(Duration.ofHours(1));
            events.tick();
        }
        assertThat(Flaky.calls).isEqualTo(10);
        assertThat(db.sql("SELECT last_error FROM shared.inbox_events WHERE failed_at IS NOT NULL")
                        .query(String.class)
                        .single())
                .contains("not yet");

        Flaky.broken = false;
        db.sql("UPDATE shared.inbox_events SET failed_at = NULL, attempts = 0, next_attempt_at = now()").update();
        assertThat(events.tick()).isEqualTo(1);
        assertThat(Steady.calls).isEqualTo(1);
        assertThat(purge.purge(clock.instant().plusSeconds(1))).as("two handlers and the event").isEqualTo(3);
    }
}
