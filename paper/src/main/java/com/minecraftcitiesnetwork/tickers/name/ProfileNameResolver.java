package com.minecraftcitiesnetwork.tickers.name;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * The built-in resolver: answers from the players this plugin has seen join. A lookup that fails
 * is logged here, so callers need not log it again.
 */
public final class ProfileNameResolver implements NameResolver {

    private final ProfileStore profiles;
    private final LoggedTasks tasks;

    public ProfileNameResolver(@NotNull ProfileStore profiles, @NotNull Executor dbExecutor,
                               @NotNull Logger logger) {
        this.profiles = profiles;
        this.tasks = new LoggedTasks(dbExecutor, logger);
    }

    @Override
    public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
        return this.tasks.supply("look up a player by name", () -> this.profiles.byName(name).map(Profile::uuid));
    }

    @Override
    public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
        if (players.isEmpty()) {
            return CompletableFuture.completedFuture(Map.of());
        }
        return this.tasks.supply("look up players' names", () -> {
            Map<UUID, Optional<String>> names = new HashMap<>();
            for (UUID player : players) {
                names.put(player, Optional.empty());
            }
            for (Profile profile : this.profiles.byUuids(names.keySet())) {
                names.put(profile.uuid(), Optional.of(profile.name()));
            }
            return Map.copyOf(names);
        });
    }
}
