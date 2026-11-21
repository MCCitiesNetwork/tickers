package com.minecraftcitiesnetwork.tickers.namebook;

import com.minecraftcitiesnetwork.namebook.api.Namebook;
import com.minecraftcitiesnetwork.namebook.api.NamebookFinder;
import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.plugin.ServicesManager;
import org.jetbrains.annotations.NotNull;

/** The only class that names Namebook's types. Nothing here may be touched unless Namebook is enabled. */
public final class NamebookBinding {

    private NamebookBinding() {
    }

    /** Namebook as a name resolver; empty when it has not registered its service. */
    public static @NotNull Optional<NameResolverApi> find(@NotNull ServicesManager services) {
        return NamebookFinder.find(services).map(NamebookBinding::resolver);
    }

    /**
     * Namebook answers both questions directly. Anything it does not know, or fails on, Tickers
     * answers itself: that fallback is in the plugin, not here.
     */
    static @NotNull NameResolverApi resolver(@NotNull Namebook namebook) {
        return new NameResolverApi() {
            @Override
            public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
                return namebook.uuidOf(name);
            }

            @Override
            public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
                return namebook.namesOf(players);
            }
        };
    }
}
