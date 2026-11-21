package com.minecraftcitiesnetwork.tickers.config;

import org.jetbrains.annotations.NotNull;

/**
 * A label tickets are opened under.
 *
 * @param label MiniMessage, carrying the category's own colour
 */
public record MenuCategory(@NotNull String id, @NotNull String label, boolean descriptionRequired) {
}
