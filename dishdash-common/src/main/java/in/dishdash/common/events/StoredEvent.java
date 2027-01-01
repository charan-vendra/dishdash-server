package in.dishdash.common.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** An event as it travels between services (this is the JSON on Kafka). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StoredEvent(
        UUID id, String type, String aggregateType, String aggregateId, Map<String, Object> payload, Instant occurredAt) {
    public UUID aggregateUuid() {
        return UUID.fromString(aggregateId);
    }

    public String text(String key) {
        return payload.get(key) instanceof String s ? s : null;
    }
}
