package com.minecraftcitiesnetwork.tickers;

import org.jetbrains.annotations.NotNull;

/**
 * A failure of background work that {@link LoggedTasks} has already logged. Whoever handles the
 * future next can tell from it that the cause is in the log, and need only tell the player.
 */
public final class LoggedFailure extends RuntimeException {

    private static final long serialVersionUID = 1L;

    LoggedFailure(@NotNull String what, @NotNull Throwable cause) {
        super("Could not " + what + ". The cause is already logged.", cause);
    }
}
