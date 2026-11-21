package com.minecraftcitiesnetwork.tickers.namebook;

import com.minecraftcitiesnetwork.namebook.api.Namebook;
import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import com.minecraftcitiesnetwork.tickers.name.SwappableNameResolver;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NamebookResolverTest {

    private static final UUID BEDROCK = UUID.randomUUID();
    private static final UUID SEEN = UUID.randomUUID();

    /** A Namebook that knows one Bedrock player, and can be made to fail. */
    private static final class FakeNamebook implements Namebook {

        private boolean broken;

        @Override
        public CompletableFuture<Optional<String>> nameOf(UUID player) {
            return CompletableFuture.completedFuture(BEDROCK.equals(player) ? Optional.of(".Alex") : Optional.empty());
        }

        @Override
        public CompletableFuture<Optional<UUID>> uuidOf(String name) {
            if (this.broken) {
                return CompletableFuture.failedFuture(new IllegalStateException("Namebook is down"));
            }
            return CompletableFuture.completedFuture(".Alex".equals(name) ? Optional.of(BEDROCK) : Optional.empty());
        }

        @Override
        public CompletableFuture<Map<UUID, Optional<String>>> namesOf(Collection<UUID> players) {
            if (this.broken) {
                return CompletableFuture.failedFuture(new IllegalStateException("Namebook is down"));
            }
            Map<UUID, Optional<String>> names = new HashMap<>();
            players.forEach(player -> names.put(player,
                    BEDROCK.equals(player) ? Optional.of(".Alex") : Optional.empty()));
            return CompletableFuture.completedFuture(names);
        }

        @Override
        public CompletableFuture<Map<String, Optional<UUID>>> uuidsOf(Collection<String> names) {
            return CompletableFuture.completedFuture(Map.of());
        }
    }

    /** Tickers' own resolver: it has seen one player join. */
    private static final NameResolverApi OWN = new NameResolverApi() {
        @Override
        public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
            return CompletableFuture.completedFuture("Steve".equals(name) ? Optional.of(SEEN) : Optional.empty());
        }

        @Override
        public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
            Map<UUID, Optional<String>> names = new HashMap<>();
            players.forEach(player -> names.put(player, SEEN.equals(player) ? Optional.of("Steve") : Optional.empty()));
            return CompletableFuture.completedFuture(names);
        }
    };

    private final FakeNamebook namebook = new FakeNamebook();
    private final SwappableNameResolver names = new SwappableNameResolver(OWN);

    @Test
    void aNameNamebookKnowsIsResolvedThroughIt() {
        this.names.replace(NamebookBinding.resolver(this.namebook));

        Assertions.assertEquals(Optional.of(BEDROCK), this.names.uuidOf(".Alex").join());
        Assertions.assertEquals(Map.of(BEDROCK, Optional.of(".Alex"), SEEN, Optional.of("Steve")),
                this.names.namesOf(List.of(BEDROCK, SEEN)).join());
    }

    @Test
    void aNamebookFailureFallsBackToTheHostResolver() {
        this.names.replace(NamebookBinding.resolver(this.namebook));
        this.namebook.broken = true;

        Assertions.assertEquals(Optional.of(SEEN), this.names.uuidOf("Steve").join());
        Assertions.assertEquals(Map.of(SEEN, Optional.of("Steve")), this.names.namesOf(List.of(SEEN)).join());
    }

    @Test
    void shutdownRestoresThePreviousResolver() {
        NameResolverApi previous = this.names.replace(NamebookBinding.resolver(this.namebook));

        this.names.replace(previous);

        Assertions.assertEquals(Optional.empty(), this.names.uuidOf(".Alex").join());
    }
}
