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
 * <p>Reloads asked for while one is under way wait their turn, and each reads the file only once
 * the one before has finished with it. Reading can also write, when a missing file is put back
 * from the defaults, and two at once could have one read what the other was half-way through
 * writing. In turn, the one asked for last is also the one left in force.
 */
public final class BackgroundReload {

    private final Executor background;
    private final Executor mainThread;
    /** The newest read asked for, which the next one waits for. Guarded by this. */
    private CompletableFuture<?> lastRead = CompletableFuture.completedFuture(null);

    /**
     * @param background runs the read, which blocks on the disk
     * @param mainThread runs what puts the result in force, in the order it is given them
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
     * @return done once the result is in force; failed when the read or apply fails
     */
    public <T> @NotNull CompletableFuture<Void> reload(@NotNull Supplier<T> read, @NotNull Consumer<T> apply) {
        CompletableFuture<T> loaded;
        synchronized (this) {
            // After the read before it, whether or not that one worked.
            loaded = this.lastRead.handle((before, thrown) -> null)
                    .thenApplyAsync(turn -> read.get(), this.background);
            this.lastRead = loaded;
        }
        return loaded.thenAcceptAsync(apply, this.mainThread);
    }
}
