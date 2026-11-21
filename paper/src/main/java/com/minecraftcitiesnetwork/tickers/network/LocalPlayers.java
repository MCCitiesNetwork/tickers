package com.minecraftcitiesnetwork.tickers.network;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.audience.Audience;
import org.jetbrains.annotations.NotNull;

/** The players on this server, as far as delivering alerts needs them. Main thread only. */
public interface LocalPlayers {

    @NotNull Collection<UUID> online();

    /** Where to send a message for this player; empty if they are not on this server. */
    @NotNull Optional<Audience> audience(@NotNull UUID player);

    /** Checked live, so a player granted a permission counts at once, with no need to rejoin. */
    boolean hasPermission(@NotNull UUID player, @NotNull String permission);

    void playSound(@NotNull UUID player, @NotNull String sound);
}
