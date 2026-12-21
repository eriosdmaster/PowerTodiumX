package dev.powertodiumx.scheduler;

import java.util.concurrent.ScheduledFuture;

public final class AsyncTask {
    private final ScheduledFuture<?> future;

    AsyncTask(ScheduledFuture<?> future) {
        this.future = future;
    }

    public boolean cancel(boolean mayInterruptIfRunning) {
        return future.cancel(mayInterruptIfRunning);
    }

    public boolean isCancelled() {
        return future.isCancelled();
    }

    public boolean isDone() {
        return future.isDone();
    }
}
