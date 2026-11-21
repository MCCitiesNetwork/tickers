package com.minecraftcitiesnetwork.tickers.config;

import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NetworkSettingsTest {

    @Test
    void aServerIdThatIsNotListedUnderServersIsRejected() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new NetworkSettings("hub", "redis://x:6379", "", "",
                Map.of("lobby", new ServerAddress("localhost", 25565))));
    }

    @Test
    void aListedServerIdIsAccepted() {
        NetworkSettings settings = new NetworkSettings("lobby", "redis://x:6379", "", "",
                Map.of("lobby", new ServerAddress("localhost", 25565)));

        Assertions.assertEquals(25565, settings.servers().get("lobby").port());
    }
}
