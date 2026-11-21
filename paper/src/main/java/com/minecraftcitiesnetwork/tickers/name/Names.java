package com.minecraftcitiesnetwork.tickers.name;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** How a player is shown once their name has been looked up. */
public final class Names {

    private static final int SHORT_UUID_LENGTH = 8;

    private Names() {
    }

    /** The resolved name, or the first eight characters of the UUID when no name is known. */
    public static @NotNull String display(@NotNull UUID player, @NotNull Map<UUID, Optional<String>> resolved) {
        return resolved.getOrDefault(player, Optional.empty())
                .orElseGet(() -> player.toString().substring(0, SHORT_UUID_LENGTH));
    }
}
