package com.minecraftcitiesnetwork.tickers.api;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/**
 * Remembers which chat channel a player was in before ticket chat, so they can be put back in it
 * on whichever server they are on when the ticket ends.
 */
public interface ChatReturnApi {

    /** Remembers the channel, unless one is already remembered for this player. */
    @NotNull CompletableFuture<Void> save(@NotNull UUID player, @NotNull String channel);

    /** Reads and forgets the remembered channel. */
    @NotNull CompletableFuture<Optional<String>> take(@NotNull UUID player);
}
