package in.dishdash.common.events;

import lombok.RequiredArgsConstructor;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Moves committed events from the outbox to Kafka, in order. One replica at a time does it (advisory lock), which is what
 * keeps the order. A crash between publishing and committing sends an event twice; consumers expect that.
 */
@RequiredArgsConstructor
public class OutboxRelay {
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final EventTransport transport;
    private final JsonMapper json;

    private record Row(String topic, StoredEvent event) {}


    /** Publishes one batch. Returns how many events were sent. */
    public int tick() {
        Integer n = tx.execute(s -> {
            boolean mine = db.sql("SELECT pg_try_advisory_xact_lock(hashtext('shared.outbox'))")
                    .query(Boolean.class)
                    .single();
            if (!mine) return 0;
            List<Row> rows = db.sql("""
                    SELECT id, topic, type, aggregate_type, aggregate_id, payload, occurred_at
                    FROM shared.outbox_events WHERE published_at IS NULL ORDER BY seq LIMIT 50""")
                    .query((rs, i) -> new Row(rs.getString("topic"), read(rs, json)))
                    .list();
            for (Row r : rows) transport.publish(r.topic, r.event);
            if (!rows.isEmpty())
                db.sql("UPDATE shared.outbox_events SET published_at = now() WHERE id IN (:ids)")
                        .param("ids", rows.stream().map(r -> r.event.id()).toList())
                        .update();
            return rows.size();
        });
        return n == null ? 0 : n;
    }

    static StoredEvent read(ResultSet rs, JsonMapper json) throws SQLException {
        return new StoredEvent(
                rs.getObject("id", UUID.class),
                rs.getString("type"),
                rs.getString("aggregate_type"),
                rs.getString("aggregate_id"),
                json.readValue(rs.getString("payload"), MAP),
                rs.getTimestamp("occurred_at").toInstant());
    }
}
