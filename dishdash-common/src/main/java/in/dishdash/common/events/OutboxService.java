package in.dishdash.common.events;

import lombok.RequiredArgsConstructor;
import in.dishdash.common.Ids;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transactional outbox: the change and the news of it are committed together or not at all. MANDATORY makes it
 * impossible to announce something outside the transaction that did it.
 */
@RequiredArgsConstructor
public class OutboxService {
    private final JdbcClient db;
    private final JsonMapper json;
    private final Runnable afterCommit;


    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, DomainEvent event) {
        db.sql("""
                INSERT INTO shared.outbox_events (id, topic, type, aggregate_type, aggregate_id, payload)
                VALUES (:id, :topic, :type, :aggregateType, :aggregateId, CAST(:payload AS jsonb))""")
                .param("id", Ids.next())
                .param("topic", topic)
                .param("type", event.type())
                .param("aggregateType", event.aggregateType())
                .param("aggregateId", event.aggregateId())
                .param("payload", json.writeValueAsString(event.payload()))
                .update();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                afterCommit.run();
            }
        });
    }
}
