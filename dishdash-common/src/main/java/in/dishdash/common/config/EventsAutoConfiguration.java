package in.dishdash.common.config;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.events.*;
import java.time.Clock;
import java.util.function.Consumer;
import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.Message;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Outbox, inbox, audit and scheduling, for every service that owns a database. */
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
            "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration",
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.cloud.stream.function.FunctionConfiguration"
        })
@ConditionalOnBean(DataSource.class)
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "10m")
public class EventsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    EventTransport eventTransport(StreamBridge bridge, JsonMapper json) {
        return new StreamBridgeTransport(bridge, json);
    }

    @Bean
    OutboxRelay outboxRelay(JdbcClient db, TransactionTemplate tx, EventTransport transport, JsonMapper json) {
        return new OutboxRelay(db, tx, transport, json);
    }

    @Bean
    PollingLoop outboxLoop(OutboxRelay relay, DishDashProperties p) {
        return new PollingLoop("outbox-relay", relay::tick, p.events().pollMs(), p.events().autoStart());
    }

    @Bean
    OutboxService outboxService(JdbcClient db, JsonMapper json, @Lazy PollingLoop outboxLoop) {
        return new OutboxService(db, json, outboxLoop::wake);
    }

    @Bean
    Audit audit(OutboxService outbox) {
        return new Audit(outbox);
    }

    @Bean
    EventPurge eventPurge(JdbcClient db, Clock clock) {
        return new EventPurge(db, clock);
    }

    @Bean
    LockProvider lockProvider(DataSource source) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(new JdbcTemplate(source))
                .withTableName("shared.shedlock")
                .usingDbTime()
                .build());
    }

    /** Only for services that listen to others (dishdash.events.topics is set). */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty("dishdash.events.topics")
    static class Listening {
        @Bean
        EventHandlers eventHandlers(ApplicationContext context) {
            return new EventHandlers(context);
        }

        @Bean
        Inbox inbox(JdbcClient db, TransactionTemplate tx, EventHandlers handlers, JsonMapper json, Clock clock) {
            TransactionTemplate separately = new TransactionTemplate(tx.getTransactionManager());
            separately.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return new Inbox(db, tx, separately, handlers, json, clock);
        }

        @Bean
        PollingLoop inboxLoop(Inbox inbox, DishDashProperties p) {
            return new PollingLoop("inbox", inbox::tick, p.events().pollMs(), p.events().autoStart());
        }

        /** The Kafka consumer (Spring Cloud Function; bound in dishdash-common.yml). */
        @Bean
        Consumer<Message<byte[]>> domainEvents(Inbox inbox, PollingLoop inboxLoop, JsonMapper json) {
            return m -> {
                inbox.receive(json.readValue(m.getPayload(), StoredEvent.class));
                inboxLoop.wake();
            };
        }
    }

}
