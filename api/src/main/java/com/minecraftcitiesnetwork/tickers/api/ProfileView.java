package com.minecraftcitiesnetwork.tickers.api;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * What is remembered about a player from the last time they joined.
 *
 * @param name       their name then
 * @param lastServer the server they were last on
 * @param staff      whether they were staff then
 * @param tier       their staff tier then, if they had one
 */
public record ProfileView(@NotNull UUID uuid, @NotNull String name, @NotNull String lastServer, boolean staff,
                          @NotNull Optional<String> tier) {
}
