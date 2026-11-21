package com.minecraftcitiesnetwork.tickers.network;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.audience.Audience;
import org.jetbrains.annotations.NotNull;

/** The players on "this server", for tests. */
public final class FakeLocalPlayers implements LocalPlayers {

    private final Map<UUID, RecordingAudience> online = new HashMap<>();
    private final Set<UUID> staff = new HashSet<>();
    public final List<UUID> heardSound = new ArrayList<>();

    public @NotNull RecordingAudience player(@NotNull UUID uuid) {
        return this.online.computeIfAbsent(uuid, ignored -> new RecordingAudience());
    }

    public @NotNull RecordingAudience staff(@NotNull UUID uuid) {
        this.staff.add(uuid);
        return player(uuid);
    }

    @Override
    public @NotNull Collection<UUID> online() {
        return List.copyOf(this.online.keySet());
    }

    @Override
    public @NotNull Optional<Audience> audience(@NotNull UUID player) {
        return Optional.ofNullable(this.online.get(player));
    }

    @Override
    public boolean hasPermission(@NotNull UUID player, @NotNull String permission) {
        return this.staff.contains(player);
    }

    @Override
    public void playSound(@NotNull UUID player, @NotNull String sound) {
        this.heardSound.add(player);
    }
}
