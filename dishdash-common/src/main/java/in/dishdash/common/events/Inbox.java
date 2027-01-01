package in.dishdash.common.events;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives events from Kafka and runs this service's handlers for them.
 *
 * <p>Receiving only stores the event (a repeat is ignored), so the consumer never blocks on a slow or failing handler.
 * Processing retries with growing pauses: 5 s doubling up to an hour, and after 10 attempts the event is parked
 * ({@code failed_at}) for a person. Handlers that already succeeded for an event are not run again.
 */
@Slf4j
@RequiredArgsConstructor
public class Inbox {
    public static final int MAX_ATTEMPTS = 10;
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final TransactionTemplate separately;
    private final EventHandlers handlers;
    private final JsonMapper json;
    private final Clock clock;

    private record Row(StoredEvent event, int attempts) {}

    public void receive(StoredEvent e) {
        if (handlers.forType(e.type()).isEmpty()) return; // not something this service cares about
        db.sql("""
                INSERT INTO shared.inbox_events (id, type, aggregate_type, aggregate_id, payload, occurred_at, next_attempt_at)
                VALUES (:id, :type, :aggregateType, :aggregateId, CAST(:payload AS jsonb), :at, :now)
                ON CONFLICT (id) DO NOTHING""")
                .param("id", e.id())
                .param("type", e.type())
                .param("aggregateType", e.aggregateType())
                .param("aggregateId", e.aggregateId())
                .param("payload", json.writeValueAsString(e.payload()))
                .param("at", Timestamp.from(e.occurredAt()))
                .param("now", now())
                .update();
    }

    /** Processes events that are due, oldest first. Returns how many were taken. */
    public int tick() {
        int done = 0;
        while (done < 50 && Boolean.TRUE.equals(tx.execute(s -> one()))) done++;
        return done;
    }

    /** One event per transaction. The row stays locked while its handlers run, so replicas never share an event. */
    private boolean one() {
        Row row = db.sql("""
                SELECT id, type, aggregate_type, aggregate_id, payload, occurred_at, attempts
                FROM shared.inbox_events
                WHERE processed_at IS NULL AND failed_at IS NULL AND next_attempt_at <= :now
                ORDER BY seq LIMIT 1 FOR UPDATE SKIP LOCKED""")
                .param("now", now())
                .query((rs, i) -> new Row(OutboxRelay.read(rs, json), rs.getInt("attempts")))
                .optional()
                .orElse(null);
        if (row == null) return false;

        Exception failure = null;
        for (EventHandlers.Handler h : handlers.forType(row.event.type())) {
            if (isDone(h.id(), row.event.id())) continue;
            try {
                // Its own transaction: what the handler did and the note that it is done stand or fall together, and a
                // failure cannot undo the bookkeeping below.
                separately.executeWithoutResult(s -> {
                    try {
                        h.run(row.event);
                    } catch (RuntimeException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new IllegalStateException(e.getMessage(), e);
                    }
                    markDone(h.id(), row.event.id());
                });
            } catch (Exception e) {
                failure = e;
                log.warn("Handler {} failed for {}/{}: {}", h.id(), row.event.type(), row.event.id(), e.getMessage());
            }
        }
        if (failure == null) {
            db.sql("UPDATE shared.inbox_events SET processed_at = :now WHERE id = :id")
                    .param("now", now())
                    .param("id", row.event.id())
                    .update();
            return true;
        }
        int attempts = row.attempts + 1;
        boolean parked = attempts >= MAX_ATTEMPTS;
        String message = String.valueOf(failure.getMessage());
        db.sql("""
                UPDATE shared.inbox_events
                SET attempts = :attempts, last_error = :error, next_attempt_at = :next, failed_at = CAST(:failed AS timestamptz)
                WHERE id = :id""")
                .param("attempts", attempts)
                .param("error", message.substring(0, Math.min(500, message.length())))
                .param("next", Timestamp.from(clock.instant().plusMillis(backoffMs(attempts))))
                .param("failed", parked ? now() : null)
                .param("id", row.event.id())
                .update();
        if (parked) log.error("Event {}/{} was given up after {} attempts", row.event.type(), row.event.id(), attempts);
        return true;
    }

    static long backoffMs(int attempts) {
        return Math.min(5_000L << attempts, 3_600_000L);
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }

    private boolean isDone(String handler, UUID id) {
        return db.sql("SELECT count(*) FROM shared.processed_events WHERE handler = :h AND event_id = :id")
                        .param("h", handler)
                        .param("id", id)
                        .query(Integer.class)
                        .single()
                > 0;
    }

    private void markDone(String handler, UUID id) {
        db.sql("INSERT INTO shared.processed_events (handler, event_id) VALUES (:h, :id) ON CONFLICT DO NOTHING")
                .param("h", handler)
                .param("id", id)
                .update();
    }
}
