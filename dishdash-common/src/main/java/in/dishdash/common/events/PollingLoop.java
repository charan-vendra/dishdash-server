package in.dishdash.common.events;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import org.springframework.context.SmartLifecycle;

/**
 * Runs a batch job over and over on its own thread: again at once while there is work, otherwise after {@code pollMs} or
 * as soon as somebody calls {@link #wake()}. Stops cleanly on shutdown.
 */
@Slf4j
@RequiredArgsConstructor
public class PollingLoop implements SmartLifecycle {
    private final String name;
    private final IntSupplier batch;
    private final long pollMs;
    private final boolean autoStart;
    private final Semaphore wakeUps = new Semaphore(0);
    private volatile Thread thread;


    public void wake() {
        if (wakeUps.availablePermits() == 0) wakeUps.release();
    }

    @Override
    public void start() {
        Thread t = new Thread(this::run, name);
        thread = t;
        t.start();
    }

    private void run() {
        while (thread == Thread.currentThread()) {
            int done = 0;
            try {
                done = batch.getAsInt();
            } catch (Exception e) {
                log.error("{} failed, trying again shortly: {}", name, e.getMessage());
            }
            if (done > 0) continue;
            try {
                if (wakeUps.tryAcquire(pollMs, TimeUnit.MILLISECONDS)) wakeUps.drainPermits();
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    @Override
    public void stop() {
        Thread t = thread;
        thread = null;
        if (t == null) return;
        wakeUps.release();
        try {
            t.join(10_000); // let the batch in hand finish
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return thread != null;
    }

    @Override
    public boolean isAutoStartup() {
        return autoStart;
    }
}
