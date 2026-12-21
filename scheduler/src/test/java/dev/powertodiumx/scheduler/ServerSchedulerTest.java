package dev.powertodiumx.scheduler;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerSchedulerTest {
    @Test
    void runsSyncTasksOnlyOnTick() {
        try (ServerScheduler scheduler = new ServerScheduler("test-sync")) {
            AtomicInteger calls = new AtomicInteger();
            scheduler.scheduleSync(calls::incrementAndGet);

            assertEquals(0, calls.get());
            assertEquals(1, scheduler.runPendingSyncTasks());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void doesNotRunCancelledSyncTask() {
        try (ServerScheduler scheduler = new ServerScheduler("test-sync")) {
            AtomicInteger calls = new AtomicInteger();
            SyncTask task = scheduler.scheduleSync(calls::incrementAndGet);
            task.cancel();

            assertEquals(0, scheduler.runPendingSyncTasks());
            assertEquals(0, calls.get());
        }
    }

    @Test
    void runsAsyncTask() throws InterruptedException {
        try (ServerScheduler scheduler = new ServerScheduler("test-async")) {
            CountDownLatch latch = new CountDownLatch(1);
            scheduler.scheduleAsync(latch::countDown, Duration.ofMillis(10));

            assertTrue(latch.await(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void rejectsNonPositivePeriod() {
        try (ServerScheduler scheduler = new ServerScheduler("test-async")) {
            assertThrows(IllegalArgumentException.class,
                    () -> scheduler.scheduleAsyncAtFixedRate(() -> {
                    }, Duration.ZERO, Duration.ZERO));
        }
    }

    @Test
    void rejectsTasksAfterShutdown() {
        ServerScheduler scheduler = new ServerScheduler("test-sync");
        scheduler.shutdown();

        assertThrows(IllegalStateException.class, () -> scheduler.scheduleSync(() -> {
        }));
    }
}
