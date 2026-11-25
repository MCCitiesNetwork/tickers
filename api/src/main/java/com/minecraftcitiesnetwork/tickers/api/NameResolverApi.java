package com.minecraftcitiesnetwork.tickers.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/**
 * Turns names into players and players into their current names. Tickets store only UUIDs, so
 * every screen that shows a name asks here.
 */
public interface NameResolverApi {

    @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name);

    /** Every requested player is a key of the result; a player with no known name maps to empty. */
    @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players);

    /**
     * How a player is shown once names have been looked up: their name, or the first eight
     * characters of their UUID when no name is known or they were not looked up.
     */
    static @NotNull String display(@NotNull UUID player, @NotNull Map<UUID, Optional<String>> resolved) {
        return resolved.getOrDefault(player, Optional.empty()).orElseGet(() -> player.toString().substring(0, 8));
    }
}
