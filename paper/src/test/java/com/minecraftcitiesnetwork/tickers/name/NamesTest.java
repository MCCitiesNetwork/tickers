package com.minecraftcitiesnetwork.tickers.name;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NamesTest {

    @Test
    void aResolvedNameIsShown() {
        UUID player = UUID.randomUUID();

        Assertions.assertEquals("Steve", Names.display(player, Map.of(player, Optional.of("Steve"))));
    }

    @Test
    void anUnknownPlayerShowsAsTheFirstEightCharactersOfTheirUuid() {
        UUID player = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

        Assertions.assertEquals("123e4567", Names.display(player, Map.of(player, Optional.empty())));
        Assertions.assertEquals("123e4567", Names.display(player, Map.of()));
    }
}
