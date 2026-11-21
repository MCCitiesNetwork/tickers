package com.minecraftcitiesnetwork.tickers.name;

import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;

/**
 * The resolver everything in the plugin holds. A feature module may put another source of names
 * in front of the plugin's own; whatever that source does not know, or fails to answer, is
 * still answered from the players the plugin has seen join.
 */
public final class SwappableNameResolver implements NameResolver {

    private final NameResolverApi own;
    private final AtomicReference<NameResolverApi> current;

    public SwappableNameResolver(@NotNull NameResolverApi own) {
        this.own = own;
        this.current = new AtomicReference<>(own);
    }

    /** @return the source that was in use; pass it back to undo the change */
    public @NotNull NameResolverApi replace(@NotNull NameResolverApi resolver) {
        return this.current.getAndSet(resolver);
    }

    @Override
    public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
        NameResolverApi source = this.current.get();
        if (source == this.own) {
            return this.own.uuidOf(name);
        }
        return guarded(() -> source.uuidOf(name), Optional.<UUID>empty())
                .thenCompose(found -> found.isPresent() ? CompletableFuture.completedFuture(found)
                        : this.own.uuidOf(name));
    }

    @Override
    public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
        NameResolverApi source = this.current.get();
        if (source == this.own) {
            return this.own.namesOf(players);
        }
        return guarded(() -> source.namesOf(players), Map.<UUID, Optional<String>>of()).thenCompose(found -> {
            List<UUID> missing = new ArrayList<>();
            for (UUID player : players) {
                if (found.getOrDefault(player, Optional.empty()).isEmpty()) {
                    missing.add(player);
                }
            }
            if (missing.isEmpty()) {
                return CompletableFuture.completedFuture(found);
            }
            return this.own.namesOf(missing).thenApply(filled -> {
                Map<UUID, Optional<String>> all = new HashMap<>(found);
                all.putAll(filled);
                return all;
            });
        });
    }

    /** Another plugin's failure, thrown or returned, counts as "it does not know". */
    private static <T> @NotNull CompletableFuture<T> guarded(
            @NotNull Supplier<CompletableFuture<T>> call, @NotNull T otherwise) {
        try {
            return call.get().exceptionally(thrown -> otherwise);
        } catch (RuntimeException | LinkageError ex) {
            return CompletableFuture.completedFuture(otherwise);
        }
    }
}
