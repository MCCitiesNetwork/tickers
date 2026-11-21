package com.minecraftcitiesnetwork.tickers.player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** The server as far as moving players goes, for tests. It records what was done. */
public final class FakeMoveTarget implements MoveTarget {

    public final Set<UUID> local = new HashSet<>();
    public final Map<UUID, Place> places = new HashMap<>();
    public final Set<String> missingWorlds = new HashSet<>();
    public final List<String> done = new ArrayList<>();

    @Override
    public boolean isLocal(@NotNull UUID player) {
        return this.local.contains(player);
    }

    @Override
    public @NotNull Optional<Place> placeOf(@NotNull UUID player) {
        return Optional.ofNullable(this.places.get(player));
    }

    @Override
    public void teleportToPlayer(@NotNull UUID mover, @NotNull UUID target) {
        this.done.add("teleport " + mover + " to player " + target);
    }

    @Override
    public boolean teleportToPlace(@NotNull UUID mover, @NotNull Place place) {
        if (this.missingWorlds.contains(place.world())) {
            return false;
        }
        this.done.add("teleport " + mover + " to " + place.world() + " " + place.x());
        return true;
    }

    @Override
    public void transfer(@NotNull UUID mover, @NotNull String host, int port) {
        this.done.add("transfer " + mover + " to " + host + ":" + port);
    }
}
