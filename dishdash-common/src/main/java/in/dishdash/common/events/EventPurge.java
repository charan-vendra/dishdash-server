package in.dishdash.common.events;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/** Finished events are kept for two weeks. Unsent and parked ones are kept until somebody has looked at them. */
@RequiredArgsConstructor
public class EventPurge {
    private final JdbcClient db;
    private final Clock clock;

    @Scheduled(cron = "0 40 3 * * *", zone = "Asia/Kolkata")
    @SchedulerLock(name = "events.purge", lockAtLeastFor = "PT1M")
    public void run() {
        purge(clock.instant().minus(Duration.ofDays(14)));
    }

    public int purge(Instant before) {
        Timestamp t = Timestamp.from(before);
        return db.sql("DELETE FROM shared.processed_events WHERE processed_at < :t").param("t", t).update()
                + db.sql("DELETE FROM shared.outbox_events WHERE published_at < :t").param("t", t).update()
                + db.sql("DELETE FROM shared.inbox_events WHERE processed_at < :t").param("t", t).update();
    }
}
