package dev.powertodiumx.scheduler;

import dev.powertodiumx.utilities.Preconditions;

import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ServerScheduler implements AutoCloseable {
    private final Queue<SyncTask> syncTasks = new ConcurrentLinkedQueue<>();
    private final ScheduledExecutorService asyncExecutor;
    private final AtomicBoolean closed = new AtomicBoolean();

    public ServerScheduler(String threadName) {
        Preconditions.requireNotBlank(threadName, "threadName");
        this.asyncExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        });
    }

    public SyncTask scheduleSync(Runnable task) {
        ensureOpen();
        Preconditions.requireNonNull(task, "task");
        SyncTask syncTask = new SyncTask(task);
        syncTasks.add(syncTask);
        return syncTask;
    }

    public int runPendingSyncTasks() {
        if (closed.get()) {
            return 0;
        }
        int pending = syncTasks.size();
        int executed = 0;
        for (int index = 0; index < pending; index++) {
            SyncTask task = syncTasks.poll();
            if (task != null && task.run()) {
                executed++;
            }
        }
        return executed;
    }

    public AsyncTask scheduleAsync(Runnable task, Duration delay) {
        ensureOpen();
        Preconditions.requireNonNull(task, "task");
        Preconditions.requireNonNull(delay, "delay");
        if (delay.isNegative()) {
            throw new IllegalArgumentException("delay must not be negative");
        }
        ScheduledFuture<?> future = asyncExecutor.schedule(task, delay.toNanos(), TimeUnit.NANOSECONDS);
        return new AsyncTask(future);
    }

    public AsyncTask scheduleAsyncAtFixedRate(Runnable task, Duration initialDelay, Duration period) {
        ensureOpen();
        Preconditions.requireNonNull(task, "task");
        Preconditions.requireNonNull(initialDelay, "initialDelay");
        Preconditions.requireNonNull(period, "period");
        if (initialDelay.isNegative()) {
            throw new IllegalArgumentException("initialDelay must not be negative");
        }
        if (period.isZero() || period.isNegative()) {
            throw new IllegalArgumentException("period must be positive");
        }
        ScheduledFuture<?> future = asyncExecutor.scheduleAtFixedRate(task, initialDelay.toNanos(), period.toNanos(), TimeUnit.NANOSECONDS);
        return new AsyncTask(future);
    }

    public boolean isClosed() {
        return closed.get();
    }

    public void shutdown() {
        if (closed.compareAndSet(false, true)) {
            asyncExecutor.shutdownNow();
            syncTasks.clear();
        }
    }

    @Override
    public void close() {
        shutdown();
    }

    private void ensureOpen() {
        Preconditions.checkState(!closed.get(), "Scheduler is closed");
    }
}
