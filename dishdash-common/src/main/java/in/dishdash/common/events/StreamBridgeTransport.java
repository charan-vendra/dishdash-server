package in.dishdash.common.events;

import lombok.RequiredArgsConstructor;
import java.nio.charset.StandardCharsets;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.util.MimeTypeUtils;
import tools.jackson.databind.json.JsonMapper;

/** Kafka through Spring Cloud Stream. Producers are configured as synchronous (dishdash-common.yml). */
@RequiredArgsConstructor
public class StreamBridgeTransport implements EventTransport {
    private final StreamBridge bridge;
    private final JsonMapper json;


    @Override
    public void publish(String topic, StoredEvent event) {
        boolean sent = bridge.send(
                topic,
                MessageBuilder.withPayload(json.writeValueAsBytes(event))
                        .setHeader(KafkaHeaders.KEY, event.aggregateId().getBytes(StandardCharsets.UTF_8))
                        .setHeader("contentType", MimeTypeUtils.APPLICATION_JSON_VALUE)
                        .build());
        if (!sent) throw new IllegalStateException("The broker did not accept event " + event.id());
    }
}
