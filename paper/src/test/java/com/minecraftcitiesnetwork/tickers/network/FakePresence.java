package com.minecraftcitiesnetwork.tickers.network;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.NotNull;

/** Presence held in memory, for tests. */
public final class FakePresence implements Presence {

    private final Map<UUID, PresenceEntry> entries = new ConcurrentHashMap<>();
    public volatile boolean healthy = true;
    public volatile boolean settled = true;
    /** False while a read fails although presence looks healthy: Redis refused it, or it timed out. */
    public volatile boolean readable = true;
    /** How many times {@link #read} was asked, whether or not it could answer. */
    public final AtomicInteger reads = new AtomicInteger();
    /** False while a write cannot reach Redis: it is not made, and says so. */
    public volatile boolean reachable = true;
    /** Runs as each write starts, for a test to act while a write is going out, or to make it fail. */
    public volatile Runnable beforeWrite = () -> { };

    /** An ordinary player, not staff, on a server. */
    public static @NotNull PresenceEntry entryOn(@NotNull String server) {
        return new PresenceEntry(server, false, Optional.empty(), true);
    }

    public @NotNull FakePresence online(@NotNull UUID player, @NotNull String server) {
        this.entries.put(player, entryOn(server));
        return this;
    }

    public @NotNull FakePresence staffOnline(@NotNull UUID player, @NotNull String server, boolean onDuty) {
        this.entries.put(player, new PresenceEntry(server, true, Optional.empty(), onDuty));
        return this;
    }

    @Override
    public @NotNull Optional<Map<UUID, PresenceEntry>> read(@NotNull Collection<UUID> players) {
        this.reads.incrementAndGet();
        if (!this.readable) {
            return Optional.empty();
        }
        Map<UUID, PresenceEntry> present = new HashMap<>();
        for (UUID player : players) {
            PresenceEntry entry = this.entries.get(player);
            if (entry != null) {
                present.put(player, entry);
            }
        }
        return Optional.of(present);
    }

    @Override
    public @NotNull Optional<Map<UUID, PresenceEntry>> readAll() {
        return this.readable ? Optional.of(Map.copyOf(this.entries)) : Optional.empty();
    }

    @Override
    public boolean touchAll(@NotNull Map<UUID, PresenceEntry> present) {
        this.beforeWrite.run();
        if (this.reachable) {
            this.entries.putAll(present);
        }
        return this.reachable;
    }

    @Override
    public void refreshAll(@NotNull String server, @NotNull Map<UUID, PresenceEntry> present) {
        this.beforeWrite.run();
        if (!this.reachable) {
            return;
        }
        present.forEach((player, entry) -> {
            PresenceEntry held = this.entries.get(player);
            if (held == null || held.server().equals(server)) {
                this.entries.put(player, entry);
            }
        });
    }

    @Override
    public void removeFrom(@NotNull String server, @NotNull Collection<UUID> players) {
        this.beforeWrite.run();
        if (!this.reachable) {
            return;
        }
        for (UUID player : players) {
            PresenceEntry entry = this.entries.get(player);
            if (entry != null && entry.server().equals(server)) {
                this.entries.remove(player);
            }
        }
    }

    /** For a test to make a player absent, whichever server they were on. */
    public void gone(@NotNull UUID player) {
        this.entries.remove(player);
    }

    @Override
    public boolean healthy() {
        return this.healthy;
    }

    @Override
    public boolean settled() {
        return this.healthy && this.settled;
    }
}
