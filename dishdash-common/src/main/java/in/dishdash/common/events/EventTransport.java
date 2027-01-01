package in.dishdash.common.events;

/** Hands one event to the broker and returns only when the broker has it. */
public interface EventTransport {
    void publish(String topic, StoredEvent event);
}
