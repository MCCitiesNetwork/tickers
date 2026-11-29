package com.minecraftcitiesnetwork.tickers.chat;

import java.time.Duration;
import org.jetbrains.annotations.NotNull;

/** Runs something on the main thread after a wait. The server's scheduler, or a test that does not wait. */
@FunctionalInterface
public interface Later {

    /**
     * Must not run the task before it returns.
     *
     * @return cancels the task; does nothing once it has run
     */
    @NotNull Runnable run(@NotNull Duration wait, @NotNull Runnable task);
}
