package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PresenceHeartbeatTest {

    @Test
    void everyLocalPlayerIsTouchedWithTheirCurrentEntry() {
        FakePresence presence = new FakePresence();
        UUID player = UUID.randomUUID();
        PresenceEntry entry = new PresenceEntry("lobby", true, Optional.of("helper"), false);

        new PresenceHeartbeat(presence, () -> Map.of(player, entry), Runnable::run).run();

        Assertions.assertEquals(Optional.of(entry), presence.of(player));
    }
}
