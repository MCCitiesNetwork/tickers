package com.minecraftcitiesnetwork.tickers.network;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/** Presence held in memory, for tests. */
public final class FakePresence implements Presence {

    private final Map<UUID, PresenceEntry> entries = new ConcurrentHashMap<>();
    public volatile boolean healthy = true;
    public volatile boolean settled = true;

    public @NotNull FakePresence online(@NotNull UUID player, @NotNull String server) {
        this.entries.put(player, new PresenceEntry(server, false, Optional.empty(), true));
        return this;
    }

    public @NotNull FakePresence staffOnline(@NotNull UUID player, @NotNull String server, boolean onDuty) {
        this.entries.put(player, new PresenceEntry(server, true, Optional.empty(), onDuty));
        return this;
    }

    @Override
    public @NotNull Optional<PresenceEntry> of(@NotNull UUID player) {
        return Optional.ofNullable(this.entries.get(player));
    }

    @Override
    public @NotNull Map<UUID, PresenceEntry> ofAll(@NotNull Collection<UUID> players) {
        Map<UUID, PresenceEntry> present = new HashMap<>();
        for (UUID player : players) {
            PresenceEntry entry = this.entries.get(player);
            if (entry != null) {
                present.put(player, entry);
            }
        }
        return present;
    }

    @Override
    public @NotNull Map<UUID, PresenceEntry> all() {
        return Map.copyOf(this.entries);
    }

    @Override
    public boolean anyStaffOnDuty() {
        return this.entries.values().stream().anyMatch(entry -> entry.staff() && entry.onDuty());
    }

    @Override
    public void touch(@NotNull UUID player, @NotNull PresenceEntry entry) {
        this.entries.put(player, entry);
    }

    @Override
    public void remove(@NotNull UUID player) {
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
