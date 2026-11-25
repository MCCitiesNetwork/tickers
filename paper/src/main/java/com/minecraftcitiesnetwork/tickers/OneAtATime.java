package com.minecraftcitiesnetwork.tickers;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps work that a timer starts from piling up. A timer keeps firing whether or not the last run
 * has finished, so when the database or Redis is slow its runs would queue behind one another,
 * take every thread of the pool, and all run at once when it came back. With this, a run that
 * comes due while the last one is still waiting or running is skipped.
 */
public final class OneAtATime {

    private final AtomicBoolean busy = new AtomicBoolean();

    /** @return whether the work was queued; false when the last is not finished, or the executor refused it */
    public boolean runOn(@NotNull Executor executor, @NotNull Runnable work) {
        if (!this.busy.compareAndSet(false, true)) {
            return false;
        }
        try {
            executor.execute(() -> {
                try {
                    work.run();
                } finally {
                    this.busy.set(false);
                }
            });
            return true;
        } catch (RejectedExecutionException ex) {
            // The pool is shutting down with the plugin. Nothing was queued.
            this.busy.set(false);
            return false;
        }
    }
}
