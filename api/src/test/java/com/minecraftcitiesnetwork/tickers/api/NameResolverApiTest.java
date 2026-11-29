package com.minecraftcitiesnetwork.tickers.api;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NameResolverApiTest {

    private final UUID player = UUID.fromString("0a1b2c3d-0000-4000-8000-000000000000");

    @Test
    void aKnownNameIsShown() {
        Assertions.assertEquals("Steve", NameResolverApi.display(this.player, Map.of(this.player, Optional.of("Steve"))));
    }

    @Test
    void aPlayerWithNoKnownNameIsShownByTheStartOfTheirUuid() {
        Assertions.assertEquals("0a1b2c3d", NameResolverApi.display(this.player, Map.of(this.player, Optional.empty())));
    }

    @Test
    void aPlayerWhoWasNotLookedUpIsShownTheSameWay() {
        Assertions.assertEquals("0a1b2c3d", NameResolverApi.display(this.player, Map.of()));
    }
}
