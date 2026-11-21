package com.minecraftcitiesnetwork.tickers.name;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/**
 * Turns names into players and players into their current names. Only UUIDs are stored, so
 * every screen that shows a name asks here, once, for all the players it shows.
 */
public interface NameResolver {

    @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name);

    /** Every requested player is a key of the result; a player with no known name maps to empty. */
    @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players);
}
