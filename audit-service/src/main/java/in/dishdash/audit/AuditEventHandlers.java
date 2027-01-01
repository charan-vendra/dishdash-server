package in.dishdash.audit;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.events.OnDomainEvent;
import in.dishdash.common.events.StoredEvent;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Stores what the services report. The same event twice is one row. */
@Component
@RequiredArgsConstructor
public class AuditEventHandlers {
    private final AuditLogRepository logs;

    @OnDomainEvent(Audit.EVENT)
    public void onRecorded(StoredEvent e) {
        if (logs.existsBySourceEventId(e.id())) return;
        String actor = e.text("actorId");
        logs.saveAndFlush(AuditLog.builder()
                .actorId(actor == null ? null : UUID.fromString(actor))
                .actorType(e.text("actorType"))
                .action(e.text("action"))
                .targetType(e.text("targetType"))
                .targetId(e.text("targetId"))
                .before(map(e, "before"))
                .after(map(e, "after"))
                .metadata(map(e, "metadata"))
                .ip(e.text("ip"))
                .userAgent(e.text("userAgent"))
                .requestId(e.text("requestId"))
                .createdAt(e.occurredAt())
                .sourceEventId(e.id())
                .build());
    }

    @OnDomainEvent("identity.user.registered")
    public void onUserRegistered(StoredEvent e) {
        if (logs.existsBySourceEventId(e.id())) return;
        logs.saveAndFlush(AuditLog.builder()
                .actorType("SYSTEM")
                .action("user.registered")
                .targetType("user")
                .targetId(e.aggregateId())
                .metadata(Map.of("userType", e.text("userType")))
                .createdAt(e.occurredAt())
                .sourceEventId(e.id())
                .build());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(StoredEvent e, String key) {
        return (Map<String, Object>) e.payload().get(key);
    }
}
