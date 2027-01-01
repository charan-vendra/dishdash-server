package in.dishdash.common.testing;

import in.dishdash.common.Ids;
import in.dishdash.common.events.Inbox;
import in.dishdash.common.events.StoredEvent;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/** Delivers events to the service under test as if they had come from Kafka. */
@RequiredArgsConstructor
public class Events {
    private final Inbox inbox;

    public static StoredEvent event(String type, Object aggregateId, Map<String, Object> payload) {
        return new StoredEvent(
                Ids.next(),
                type,
                type.split("\\.")[1],
                aggregateId.toString(),
                payload,
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
    }

    public UUID deliver(String type, Object aggregateId, Map<String, Object> payload) {
        StoredEvent e = event(type, aggregateId, payload);
        deliver(e);
        return e.id();
    }

    public void deliver(StoredEvent e) {
        inbox.receive(e);
        inbox.tick();
    }

    public int tick() {
        return inbox.tick();
    }
}
