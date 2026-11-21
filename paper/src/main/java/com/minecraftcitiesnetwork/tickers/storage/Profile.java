package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * What the plugin knows about a player who has joined: their current name, where they were last
 * seen, and whether they were staff then.
 */
public record Profile(@NotNull UUID uuid, @NotNull String name, @NotNull String lastServer,
                      @NotNull Instant lastSeenTime, boolean staff, @NotNull Optional<String> tier) {
}
