package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;

/**
 * Refreshes the presence of everyone on this server before their entries expire. Run it on the
 * main thread: it reads the players there, then does the network work on the IO executor.
 */
public final class PresenceHeartbeat implements Runnable {

    private final Presence presence;
    private final Supplier<Map<UUID, PresenceEntry>> localEntries;
    private final Executor ioExecutor;

    /** @param localEntries the entry of every player on this server, read on the main thread */
    public PresenceHeartbeat(@NotNull Presence presence, @NotNull Supplier<Map<UUID, PresenceEntry>> localEntries,
                             @NotNull Executor ioExecutor) {
        this.presence = presence;
        this.localEntries = localEntries;
        this.ioExecutor = ioExecutor;
    }

    @Override
    public void run() {
        Map<UUID, PresenceEntry> entries = Map.copyOf(this.localEntries.get());
        this.ioExecutor.execute(() -> entries.forEach(this.presence::touch));
    }
}
