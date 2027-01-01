package in.dishdash.common.audit;

import lombok.RequiredArgsConstructor;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records a sensitive action. The entry is committed with the change it describes (through the outbox) and stored by
 * audit-service a moment later. If it cannot be written, the action fails: nothing sensitive happens unrecorded.
 */
@RequiredArgsConstructor
public class Audit {
    public static final String EVENT = "audit.recorded";
    private final OutboxService outbox;


    /** Joins the caller's transaction, or uses its own when there is none. */
    @Transactional
    public void record(AuditEntry entry) {
        String key = entry.targetId() != null
                ? entry.targetId()
                : entry.actorId() != null ? entry.actorId() : entry.action();
        outbox.add(Topics.AUDIT, new DomainEvent(EVENT, "audit", key, entry.toPayload()));
    }
}
