package com.minecraftcitiesnetwork.tickers.name;

import com.minecraftcitiesnetwork.tickers.storage.Profile;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.jetbrains.annotations.NotNull;

/** The built-in resolver: answers from the players this plugin has seen join. */
public final class ProfileNameResolver implements NameResolver {

    private final ProfileStore profiles;
    private final Executor dbExecutor;

    public ProfileNameResolver(@NotNull ProfileStore profiles, @NotNull Executor dbExecutor) {
        this.profiles = profiles;
        this.dbExecutor = dbExecutor;
    }

    @Override
    public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
        return CompletableFuture.supplyAsync(() -> this.profiles.byName(name).map(Profile::uuid), this.dbExecutor);
    }

    @Override
    public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
        if (players.isEmpty()) {
            return CompletableFuture.completedFuture(Map.of());
        }
        return CompletableFuture.supplyAsync(() -> {
            Map<UUID, Optional<String>> names = new HashMap<>();
            for (UUID player : players) {
                names.put(player, Optional.empty());
            }
            for (Profile profile : this.profiles.byUuids(names.keySet())) {
                names.put(profile.uuid(), Optional.of(profile.name()));
            }
            return Map.copyOf(names);
        }, this.dbExecutor);
    }
}
