package com.minecraftcitiesnetwork.tickers.player;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** What moving a player needs from the server, so the rules can be tested without one. Main thread only. */
public interface MoveTarget {

    boolean isLocal(@NotNull UUID player);

    /** Where a player on this server is standing; empty if they are not on it. */
    @NotNull Optional<Place> placeOf(@NotNull UUID player);

    /** Teleports one player on this server to another. Does nothing if either has left. */
    void teleportToPlayer(@NotNull UUID mover, @NotNull UUID target);

    /** @return false when the place's world does not exist on this server, or the player has left */
    boolean teleportToPlace(@NotNull UUID mover, @NotNull Place place);

    /** Sends the player's client to another server. That server must accept transfers. */
    void transfer(@NotNull UUID mover, @NotNull String host, int port);
}
