package com.minecraftcitiesnetwork.tickers.config;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * Reloads a config file the way a reload should: the file is read off the main thread, and what
 * was read is put in force on it. A feature module's {@code reload} is called on the main thread,
 * so each module uses one of these.
 *
 * <p>Reloads asked for while one is under way wait their turn: each reads the file only once the
 * one before has been read and put in force. Reading can also write, when a missing file is put back
 * from the defaults, and two at once could have one read what the other was half-way through
 * writing. In turn, the one asked for last is also the one left in force.
 */
public final class BackgroundReload {

    private final Executor background;
    private final Executor mainThread;
    /** The newest reload asked for, which the next one waits for. Guarded by this. */
    private CompletableFuture<Void> last = CompletableFuture.completedFuture(null);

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
     * @param folder the folder the file is in, taken now, on the calling thread, and handed to
     *               {@code read} later. A module passes its data folder here: by the time the file
     *               is read the module may have been shut down, and can no longer be asked for it
     * @param read   blocking: reads and parses the file in {@code folder}, and throws if it cannot.
     *               It runs later, on another thread
     * @param apply  puts the result in force; not called when the read fails, so what was in force stays
     * @return done once the result is in force; failed when the read or apply fails
     */
    public <T> @NotNull CompletableFuture<Void> reload(@NotNull Path folder, @NotNull Function<Path, T> read,
            @NotNull Consumer<T> apply) {
        synchronized (this) {
            // After the reload before it has been read and put in force, whether or not it worked.
            // Waiting only for its read would let this one's result reach the main thread first.
            CompletableFuture<Void> done = this.last.handle((before, thrown) -> null)
                    .thenApplyAsync(turn -> read.apply(folder), this.background)
                    .thenAcceptAsync(apply, this.mainThread);
            this.last = done;
            return done;
        }
    }
}
