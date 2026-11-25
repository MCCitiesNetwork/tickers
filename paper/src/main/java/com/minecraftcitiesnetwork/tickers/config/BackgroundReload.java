package com.minecraftcitiesnetwork.tickers.config;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * Reloads a config file the way a reload should: the file is read off the main thread, and what
 * was read is put in force on it. A feature module's {@code reload} is called on the main thread,
 * so each module uses one of these.
 *
 * <p>When two reloads overlap, the one asked for last wins, whichever read finishes last.
 */
public final class BackgroundReload {

    private final Executor background;
    private final Executor mainThread;
    /** Counts reloads as they are asked for. Guarded by this. */
    private long asked;
    /** The number of the newest reload put in force. Main thread only. */
    private long inForce;

    /**
     * @param background runs the read, which blocks on the disk
     * @param mainThread runs what puts the result in force
     */
    public BackgroundReload(@NotNull Executor background, @NotNull Executor mainThread) {
        this.background = background;
        this.mainThread = mainThread;
    }

    /** Reads on the server's async threads and applies on its main thread. */
    public static @NotNull BackgroundReload onServer(@NotNull Plugin plugin) {
        return new BackgroundReload(task -> plugin.getServer().getScheduler().runTaskAsynchronously(plugin, task),
                plugin.getServer().getScheduler().getMainThreadExecutor(plugin));
    }

    /**
     * Safe from any thread.
     *
     * @param read  blocking: reads and parses the file, and throws if it cannot. It runs later, on
     *              another thread, so it must not ask a module for anything a shutdown takes away,
     *              such as its data folder: read that first and pass it in
     * @param apply puts the result in force; not called when the read fails, so what was in force stays
     * @return done once the result is in force, or passed over for a newer one; failed when the read or apply fails
     */
    public <T> @NotNull CompletableFuture<Void> reload(@NotNull Supplier<T> read, @NotNull Consumer<T> apply) {
        long number;
        synchronized (this) {
            number = ++this.asked;
        }
        return CompletableFuture.supplyAsync(read, this.background).thenAcceptAsync(loaded -> {
            if (number > this.inForce) {
                this.inForce = number;
                apply.accept(loaded);
            }
        }, this.mainThread);
    }
}
