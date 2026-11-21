package com.minecraftcitiesnetwork.tickers.network;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Hands a moving player's destination from the server they leave to the server they join. Both
 * methods do network IO, and throw when it fails.
 */
public interface Arrivals {

    /** Records where the player should end up. It is forgotten if they do not arrive within a minute. */
    void put(@NotNull UUID mover, @NotNull Arrival arrival);

    /** Reads and removes the player's destination, so it is acted on once. */
    @NotNull Optional<Arrival> take(@NotNull UUID mover);
}
