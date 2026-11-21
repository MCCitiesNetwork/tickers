package com.minecraftcitiesnetwork.tickers.config;

import org.jetbrains.annotations.NotNull;

/**
 * One staff tier.
 *
 * @param name       how it is shown; the server owner's own MiniMessage
 * @param permission staff holding this permission are in the tier
 */
public record Tier(@NotNull String id, @NotNull String name, @NotNull String permission) {
}
