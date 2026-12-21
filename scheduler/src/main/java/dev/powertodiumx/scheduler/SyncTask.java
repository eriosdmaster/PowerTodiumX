package dev.powertodiumx.scheduler;

import java.util.concurrent.atomic.AtomicBoolean;

public final class SyncTask {
    private final Runnable task;
    private final AtomicBoolean cancelled = new AtomicBoolean();

    SyncTask(Runnable task) {
        this.task = task;
    }

    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    boolean run() {
        if (cancelled.get()) {
            return false;
        }
        task.run();
        return true;
    }
}
