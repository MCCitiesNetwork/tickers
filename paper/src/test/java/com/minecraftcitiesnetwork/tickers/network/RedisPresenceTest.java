package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ServerAddress;
import java.time.Duration;
import java.util.LinkedHashMap;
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
import redis.clients.jedis.exceptions.JedisDataException;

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
    void aServerThatHasJustStartedTrustsAbsenceOnceRedisItselfHasBeenUpForTheSettleTime()
            throws InterruptedException {
        Duration settle = Duration.ofSeconds(2);
        while (RedisConnection.uptimeIn(this.connection.client().info("server")).compareTo(settle) < 0) {
            Thread.sleep(100);
        }

        this.connection.subscribe("tickers:test", message -> { });
        for (int attempt = 0; attempt < 100 && !this.connection.healthy(); attempt++) {
            Thread.sleep(50);
        }

        // The rest of the network has been writing to this Redis all along: nothing to wait for.
        Assertions.assertTrue(new RedisPresence(this.connection, 60, settle).settled());
        Assertions.assertFalse(new RedisPresence(this.connection, 60, Duration.ofHours(1)).settled());
    }

    @Test
    void theUptimeIsReadFromWhatRedisSaysAboutItselfAndIsNothingWhenItIsNotThere() {
        Assertions.assertEquals(Duration.ofSeconds(1234), RedisConnection.uptimeIn(
                "# Server\r\nredis_version:7.4.0\r\nuptime_in_seconds:1234\r\nuptime_in_days:0\r\n"));
        Assertions.assertEquals(Duration.ZERO, RedisConnection.uptimeIn("# Server\r\nredis_version:7.4.0\r\n"));
        Assertions.assertEquals(Duration.ZERO, RedisConnection.uptimeIn("uptime_in_seconds:soon\r\n"));
    }

    @Test
    void aJoinThatCannotReachRedisSaysSoAndTheOtherWritesPassOverIt() {
        // Nothing listens on port 1, so every command fails at once.
        NetworkSettings nowhere = new NetworkSettings("lobby", "redis://localhost:1", "", "",
                Map.of("lobby", new ServerAddress("localhost", 25565)));
        try (RedisConnection unreachable = new RedisConnection(nowhere, this.executor, Logger.getLogger("test"))) {
            RedisPresence presence = new RedisPresence(unreachable, 60);
            Map<UUID, PresenceEntry> joining = Map.of(UUID.randomUUID(),
                    new PresenceEntry("lobby", false, Optional.empty(), true));

            // So that the writer keeps the join and tries it again.
            Assertions.assertFalse(presence.touchAll(joining));
            presence.refreshAll("lobby", joining);
            presence.removeFrom("lobby", joining.keySet());
        }
        Assertions.assertTrue(new RedisPresence(this.connection, 60).touchAll(Map.of(UUID.randomUUID(),
                new PresenceEntry("lobby", false, Optional.empty(), true))));
    }

    @Test
    void aJoinRedisRefusesIsThrownNotReportedAsWritten() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        Map<UUID, PresenceEntry> joining = Map.of(UUID.randomUUID(),
                new PresenceEntry("lobby", false, Optional.empty(), true));
        // Redis answers, and refuses every write: it is out of the memory it is allowed.
        this.connection.client().configSet("maxmemory", "1");
        try {
            Assertions.assertThrows(JedisDataException.class, () -> presence.touchAll(joining));
        } finally {
            this.connection.client().configSet("maxmemory", "0");
        }
        Assertions.assertTrue(presence.touchAll(joining));
    }

    @Test
    void aTouchedPlayerIsPresentWithTheirEntryAndARemovedOneIsNot() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID player = UUID.randomUUID();
        PresenceEntry entry = new PresenceEntry("lobby", true, Optional.of("helper"), true);

        presence.touch(player, entry);
        Assertions.assertEquals(Optional.of(entry), presence.of(player));

        presence.removeFrom("lobby", List.of(player));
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

    @Test
    void removingFromAServerLeavesAnEntryAnotherServerHasSinceWritten() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID switched = UUID.randomUUID();
        UUID left = UUID.randomUUID();
        PresenceEntry onSurvival = new PresenceEntry("survival", false, Optional.empty(), true);
        // The player switched to survival, whose join was written before lobby's quit.
        presence.touch(switched, onSurvival);
        presence.touch(left, new PresenceEntry("lobby", false, Optional.empty(), true));

        presence.removeFrom("lobby", List.of(switched, left, UUID.randomUUID()));

        Assertions.assertEquals(Optional.of(onSurvival), presence.of(switched));
        Assertions.assertEquals(Optional.empty(), presence.of(left));
    }

    @Test
    void removingNobodyDoesNothing() {
        RedisPresence presence = new RedisPresence(this.connection, 60);

        Assertions.assertDoesNotThrow(() -> presence.removeFrom("lobby", List.of()));
    }

    @Test
    void aRefreshWritesPlayersWhoAreAbsentOrAlreadyOnThatServer() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID fresh = UUID.randomUUID();
        UUID known = UUID.randomUUID();
        PresenceEntry freshEntry = new PresenceEntry("lobby", false, Optional.empty(), true);
        PresenceEntry offDuty = new PresenceEntry("lobby", true, Optional.of("helper"), false);
        presence.touch(known, new PresenceEntry("lobby", true, Optional.of("helper"), true));

        presence.refreshAll("lobby", Map.of(fresh, freshEntry, known, offDuty));
        presence.refreshAll("lobby", Map.of());

        Assertions.assertEquals(Map.of(fresh, freshEntry, known, offDuty), presence.all());
        Assertions.assertTrue(this.connection.client().ttl("tickers:presence:" + fresh) > 0);
    }

    @Test
    void aRefreshDoesNotTakeAPlayerAnotherServerHasSinceClaimed() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID switched = UUID.randomUUID();
        PresenceEntry onSurvival = new PresenceEntry("survival", false, Optional.empty(), true);
        // The player joined survival after lobby read its players for this heartbeat.
        presence.touch(switched, onSurvival);

        presence.refreshAll("lobby", Map.of(switched, new PresenceEntry("lobby", false, Optional.empty(), true)));

        Assertions.assertEquals(Optional.of(onSurvival), presence.of(switched));
    }

    @Test
    void aRefreshOfSeveralPlayersGivesEachTheirOwnEntry() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        Map<UUID, PresenceEntry> lobby = new LinkedHashMap<>();
        UUID elsewhere = UUID.randomUUID();
        presence.touch(elsewhere, new PresenceEntry("survival", false, Optional.empty(), true));
        for (String tier : List.of("helper", "moderator", "admin", "owner")) {
            lobby.put(UUID.randomUUID(), new PresenceEntry("lobby", true, Optional.of(tier), true));
        }
        Map<UUID, PresenceEntry> refreshed = new LinkedHashMap<>(lobby);
        // In the middle, so a slip in lining entries up with keys would show on the players after it.
        refreshed.put(elsewhere, new PresenceEntry("lobby", false, Optional.empty(), true));
        UUID last = UUID.randomUUID();
        refreshed.put(last, new PresenceEntry("lobby", true, Optional.of("trainee"), false));
        lobby.put(last, refreshed.get(last));

        presence.refreshAll("lobby", refreshed);

        Assertions.assertEquals(lobby, presence.ofAll(lobby.keySet()));
        Assertions.assertEquals("survival", presence.of(elsewhere).orElseThrow().server());
    }

    @Test
    void anEntryThatCannotBeReadIsReplacedByARefreshAndDoesNotStopTheOthers() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID corrupt = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        PresenceEntry entry = new PresenceEntry("lobby", false, Optional.empty(), true);
        this.connection.client().set("tickers:presence:" + corrupt, "not json");
        Map<UUID, PresenceEntry> refreshed = new LinkedHashMap<>();
        refreshed.put(corrupt, entry);
        refreshed.put(other, entry);

        presence.refreshAll("lobby", refreshed);

        Assertions.assertEquals(Map.of(corrupt, entry, other, entry), presence.ofAll(List.of(corrupt, other)));
    }

    @Test
    void anEntryThatCannotBeReadIsLeftByARemovalAndDoesNotStopTheOthers() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID corrupt = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        this.connection.client().set("tickers:presence:" + corrupt, "not json");
        presence.touch(other, new PresenceEntry("lobby", false, Optional.empty(), true));

        presence.removeFrom("lobby", List.of(corrupt, other));

        Assertions.assertEquals(Optional.empty(), presence.of(other));
        Assertions.assertEquals("not json", this.connection.client().get("tickers:presence:" + corrupt));
    }

    @Test
    void severalPlayersTouchedAtOnceEachGetTheirEntryWhateverWasThereBefore() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID arriving = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        PresenceEntry lobby = new PresenceEntry("lobby", false, Optional.empty(), true);
        presence.touch(arriving, new PresenceEntry("survival", false, Optional.empty(), true));

        presence.touchAll(Map.of(arriving, lobby, fresh, lobby));
        presence.touchAll(Map.of());

        Assertions.assertEquals(Map.of(arriving, lobby, fresh, lobby), presence.all());
        Assertions.assertTrue(this.connection.client().ttl("tickers:presence:" + fresh) > 0);
    }

    @Test
    void aRefreshRenewsTheTimeAnEntryHasLeft() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID player = UUID.randomUUID();
        PresenceEntry entry = new PresenceEntry("lobby", false, Optional.empty(), true);
        presence.touch(player, entry);
        this.connection.client().expire("tickers:presence:" + player, 5);

        presence.refreshAll("lobby", Map.of(player, entry));

        Assertions.assertTrue(this.connection.client().ttl("tickers:presence:" + player) > 5);
    }
}
