package com.minecraftcitiesnetwork.tickers;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Runs work in the background and logs it when it fails, so a caller can tell a player that
 * something went wrong without logging the cause again.
 */
public final class LoggedTasks {

    private final Executor executor;
    private final Logger logger;

    public LoggedTasks(@NotNull Executor executor, @NotNull Logger logger) {
        this.executor = executor;
        this.logger = logger;
    }

    /**
     * @param what what the work does, to finish the sentence "Could not …"
     * @return the work's result; it fails when the work does, after the failure is logged
     */
    public <T> @NotNull CompletableFuture<T> supply(@NotNull String what, @NotNull Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, this.executor).whenComplete((result, thrown) -> {
            if (thrown != null) {
                this.logger.log(Level.SEVERE, "Could not " + what + ".", cause(thrown));
            }
        });
    }

    /** What was actually thrown, without the wrapper a future puts around it. */
    public static @NotNull Throwable cause(@NotNull Throwable thrown) {
        return thrown instanceof CompletionException && thrown.getCause() != null ? thrown.getCause() : thrown;
    }
}
