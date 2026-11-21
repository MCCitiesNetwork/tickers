package com.minecraftcitiesnetwork.tickers.network;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RedisPresenceTest extends AbstractRedisTest {

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private RedisConnection connection;

    @BeforeEach
    void setUp() {
        this.connection = new RedisConnection(settings("lobby"), this.executor, Logger.getLogger("test"));
        this.connection.client().flushAll();
    }

    @AfterEach
    void tearDown() {
        this.connection.close();
        this.executor.shutdownNow();
    }

    @Test
    void absenceIsTrustedOnlyOnceRedisHasBeenConnectedForTheSettleTime() throws InterruptedException {
        RedisPresence quick = new RedisPresence(this.connection, 60, Duration.ZERO);
        RedisPresence slow = new RedisPresence(this.connection, 60, Duration.ofHours(1));
        // Not connected yet: nothing can be trusted.
        Assertions.assertFalse(quick.settled());

        this.connection.subscribe("tickers:test", message -> { });
        for (int attempt = 0; attempt < 100 && !this.connection.healthy(); attempt++) {
            Thread.sleep(50);
        }

        Assertions.assertTrue(quick.settled());
        // Just reconnected: other servers have not reported their players again yet.
        Assertions.assertTrue(slow.healthy());
        Assertions.assertFalse(slow.settled());
    }

    @Test
    void aTouchedPlayerIsPresentWithTheirEntryAndARemovedOneIsNot() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID player = UUID.randomUUID();
        PresenceEntry entry = new PresenceEntry("lobby", true, Optional.of("helper"), true);

        presence.touch(player, entry);
        Assertions.assertEquals(Optional.of(entry), presence.of(player));

        presence.remove(player);
        Assertions.assertEquals(Optional.empty(), presence.of(player));
    }

    @Test
    void ofAllReturnsOnlyPresentPlayers() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID present = UUID.randomUUID();
        PresenceEntry entry = new PresenceEntry("survival", false, Optional.empty(), true);
        presence.touch(present, entry);

        Assertions.assertEquals(Map.of(present, entry), presence.ofAll(List.of(present, UUID.randomUUID())));
        Assertions.assertEquals(Map.of(), presence.ofAll(List.of()));
    }

    @Test
    void anEntryExpiresAfterItsTimeToLive() throws InterruptedException {
        RedisPresence presence = new RedisPresence(this.connection, 1);
        UUID player = UUID.randomUUID();
        presence.touch(player, new PresenceEntry("lobby", false, Optional.empty(), true));

        Thread.sleep(1500);

        Assertions.assertEquals(Optional.empty(), presence.of(player));
    }

    @Test
    void anyStaffOnDutyIgnoresPlayersAndOffDutyStaff() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        presence.touch(UUID.randomUUID(), new PresenceEntry("lobby", false, Optional.empty(), true));
        presence.touch(UUID.randomUUID(), new PresenceEntry("lobby", true, Optional.empty(), false));
        Assertions.assertFalse(presence.anyStaffOnDuty());

        presence.touch(UUID.randomUUID(), new PresenceEntry("survival", true, Optional.empty(), true));
        Assertions.assertTrue(presence.anyStaffOnDuty());
    }
}
