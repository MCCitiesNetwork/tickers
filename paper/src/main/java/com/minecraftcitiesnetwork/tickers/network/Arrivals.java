package com.minecraftcitiesnetwork.tickers.network;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Hands a moving player's destination from the server they leave to the server they join. Every
 * method does network IO. None throws when Redis cannot be reached; any other failure is thrown.
 */
public interface Arrivals {

    /**
     * Records where the player should end up. It is forgotten if they do not arrive within a minute.
     *
     * @return whether it was recorded; if not, the player must not be sent
     */
    boolean put(@NotNull UUID mover, @NotNull Arrival arrival);

    /** Reads and removes the player's destination, so it is acted on once. Empty when it cannot be read. */
    @NotNull Optional<Arrival> take(@NotNull UUID mover);

    /** Drops the player's destination, if one is waiting: what it was for is over. */
    void remove(@NotNull UUID mover);
}
