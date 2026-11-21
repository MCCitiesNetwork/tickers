package com.minecraftcitiesnetwork.tickers.network;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AwayTrackerTest extends AbstractRedisTest {

    private static final Instant FIRST = Instant.parse("2026-11-21T12:00:00Z");

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private RedisConnection lobby;
    private RedisConnection survival;

    @BeforeEach
    void setUp() {
        this.lobby = new RedisConnection(settings("lobby"), this.executor, Logger.getLogger("test"));
        this.survival = new RedisConnection(settings("survival"), this.executor, Logger.getLogger("test"));
        this.lobby.client().flushAll();
    }

    @AfterEach
    void tearDown() {
        this.lobby.close();
        this.survival.close();
        this.executor.shutdownNow();
    }

    @Test
    void twoServersAgreeOnWhenAPlayerWentAway() {
        UUID player = UUID.randomUUID();

        Instant seenByLobby = new AwayTracker(this.lobby).awaySince(player, FIRST);
        Instant seenBySurvival = new AwayTracker(this.survival).awaySince(player, FIRST.plusSeconds(4));

        Assertions.assertEquals(FIRST, seenByLobby);
        Assertions.assertEquals(FIRST, seenBySurvival);
    }

    @Test
    void clearingStartsTheClockAgain() {
        UUID player = UUID.randomUUID();
        AwayTracker tracker = new AwayTracker(this.lobby);
        tracker.awaySince(player, FIRST);

        tracker.clear(player);

        Assertions.assertEquals(FIRST.plusSeconds(30), tracker.awaySince(player, FIRST.plusSeconds(30)));
    }
}
