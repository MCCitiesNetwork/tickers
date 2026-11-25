package com.minecraftcitiesnetwork.tickers.name;

import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** How a player is shown once their name has been looked up. */
public final class Names {

    private Names() {
    }

    /** The resolved name, or the first eight characters of the UUID when no name is known. */
    public static @NotNull String display(@NotNull UUID player, @NotNull Map<UUID, Optional<String>> resolved) {
        return NameResolverApi.display(player, resolved);
    }
}
