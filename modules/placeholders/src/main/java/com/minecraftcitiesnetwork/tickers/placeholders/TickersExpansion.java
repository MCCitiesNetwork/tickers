package com.minecraftcitiesnetwork.tickers.placeholders;

import java.util.Optional;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The only class that names PlaceholderAPI's types. Nothing here may be touched unless it is enabled. */
public final class TickersExpansion extends PlaceholderExpansion {

    private final PlaceholderCache cache;
    private final String version;

    private TickersExpansion(@NotNull PlaceholderCache cache, @NotNull String version) {
        this.cache = cache;
        this.version = version;
    }

    /** Registers the placeholders, and returns how to remove them again. */
    public static @NotNull Runnable register(@NotNull PlaceholderCache cache, @NotNull String version) {
        TickersExpansion expansion = new TickersExpansion(cache, version);
        expansion.register();
        return expansion::unregister;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "tickers";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Technofied";
    }

    @Override
    public @NotNull String getVersion() {
        return this.version;
    }

    @Override
    public boolean persist() {
        // Kept across /papi reload: this expansion is registered by code, not loaded from a jar.
        return true;
    }

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer player, @NotNull String params) {
        // PlaceholderAPI's own contract: null means "not one of mine".
        return this.cache.lookup(Optional.ofNullable(player).map(OfflinePlayer::getUniqueId), params).orElse(null);
    }
}
