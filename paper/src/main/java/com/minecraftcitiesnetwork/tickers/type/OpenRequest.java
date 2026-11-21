package com.minecraftcitiesnetwork.tickers.type;

import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * What the host collected from a ticket type's dialog.
 *
 * @param descriptionRequired whether the chosen category requires a description
 * @param text                typed text, by field key, exactly as the player typed it
 * @param players             player fields, by field key, already resolved to a UUID
 */
public record OpenRequest(@NotNull UUID owner, @NotNull String category, boolean descriptionRequired,
                          @NotNull Map<String, String> text, @NotNull Map<String, UUID> players) {

    public OpenRequest {
        text = Map.copyOf(text);
        players = Map.copyOf(players);
    }
}
