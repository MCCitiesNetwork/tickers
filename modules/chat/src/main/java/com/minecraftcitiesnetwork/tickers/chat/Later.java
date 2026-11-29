package com.minecraftcitiesnetwork.tickers.chat;

import java.time.Duration;
import org.jetbrains.annotations.NotNull;

/** Runs something on the main thread after a wait. The server's scheduler, or a test that does not wait. */
@FunctionalInterface
public interface Later {

    /** How long a server tick lasts. */
    long MILLIS_PER_TICK = 50;

    /**
     * Must not run the task before it returns.
     *
     * @return cancels the task; does nothing once it has run
     */
    @NotNull Runnable run(@NotNull Duration wait, @NotNull Runnable task);

    /** A wait in server ticks, of which there are twenty to a second, and never less than one. */
    static long ticks(@NotNull Duration wait) {
        return Math.max(1, wait.toMillis() / MILLIS_PER_TICK);
    }
}
