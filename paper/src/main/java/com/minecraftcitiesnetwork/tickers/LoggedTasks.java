package com.minecraftcitiesnetwork.tickers;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Runs work in the background and logs it when it fails, so that no failure is lost and a caller
 * can tell a player that something went wrong without logging the cause again.
 *
 * <p>A piece of work that fails again and again, as everything does while the database is down,
 * is logged the first time only, until it has worked again.
 */
public final class LoggedTasks {

    private final Executor executor;
    private final Logger logger;
    /** The work that failed the last time it ran, by its description. */
    private final Set<String> failing = ConcurrentHashMap.newKeySet();

    public LoggedTasks(@NotNull Executor executor, @NotNull Logger logger) {
        this.executor = executor;
        this.logger = logger;
    }

    /**
     * @param what what the work does, to finish the sentence "Could not …"
     * @return the work's result; when the work fails it fails with a {@link LoggedFailure}
     */
    public <T> @NotNull CompletableFuture<T> supply(@NotNull String what, @NotNull Supplier<T> work) {
        return watch(what, CompletableFuture.supplyAsync(work, this.executor));
    }

    /** The same, for work with no result. */
    public @NotNull CompletableFuture<Void> run(@NotNull String what, @NotNull Runnable work) {
        return watch(what, CompletableFuture.runAsync(work, this.executor));
    }

    /** Logs the failure of a future made some other way, as {@link #supply} would. */
    public <T> @NotNull CompletableFuture<T> watch(@NotNull String what, @NotNull CompletableFuture<T> future) {
        return future.handle((result, thrown) -> {
            if (thrown == null) {
                this.failing.remove(what);
                return result;
            }
            Throwable cause = cause(thrown);
            if (cause instanceof LoggedFailure logged) {
                // An earlier step of the chain failed and logged it.
                throw logged;
            }
            log(what, cause);
            throw new LoggedFailure(what, cause);
        });
    }

    /**
     * Runs work now, on this thread, and logs it if it throws. For the last step of a chain, where
     * an exception would otherwise end up in a future nobody looks at.
     */
    public void guard(@NotNull String what, @NotNull Runnable work) {
        try {
            work.run();
            this.failing.remove(what);
        } catch (RuntimeException ex) {
            log(what, ex);
        }
    }

    private void log(@NotNull String what, @NotNull Throwable cause) {
        if (this.failing.add(what)) {
            this.logger.log(Level.SEVERE, "Could not " + what + ". If it keeps failing, it is not logged again"
                    + " until it has worked.", cause);
        }
    }

    /**
     * Logs a failure at the end of a chain, unless it is one {@link LoggedTasks} logged where it
     * happened. What is left is a failure in what was done with a result, which nothing else logs.
     */
    public static void logUnlessLogged(@NotNull Logger logger, @NotNull String what, @NotNull Throwable thrown) {
        unloggedCause(thrown).ifPresent(cause -> logger.log(Level.SEVERE, "Could not " + what + ".", cause));
    }

    /** What was thrown, unless {@link LoggedTasks} logged it where it happened. */
    public static @NotNull Optional<Throwable> unloggedCause(@NotNull Throwable thrown) {
        Throwable cause = cause(thrown);
        return cause instanceof LoggedFailure ? Optional.empty() : Optional.of(cause);
    }

    /** What was actually thrown, without the wrapper a future puts around it. */
    public static @NotNull Throwable cause(@NotNull Throwable thrown) {
        return thrown instanceof CompletionException && thrown.getCause() != null ? thrown.getCause() : thrown;
    }
}
