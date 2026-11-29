package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.Await;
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
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Protocol;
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
    void absenceIsTrustedOnlyOnceRedisHasBeenConnectedForTheSettleTime() {
        RedisPresence quick = new RedisPresence(this.connection, 60, Duration.ZERO);
        RedisPresence slow = new RedisPresence(this.connection, 60, Duration.ofHours(1));
        // Not connected yet: nothing can be trusted.
        Assertions.assertFalse(quick.settled());

        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(this.connection::healthy));

        Assertions.assertTrue(quick.settled());
        // Just reconnected: other servers have not reported their players again yet.
        Assertions.assertTrue(slow.healthy());
        Assertions.assertFalse(slow.settled());
    }

    @Test
    void aServerThatHasJustStartedTrustsAbsenceOnceRedisItselfHasBeenUpForTheSettleTime() {
        Duration settle = Duration.ofSeconds(2);
        Assertions.assertTrue(Await.until(() -> RedisConnection.uptimeIn(this.connection.client().info("server"))
                .orElseThrow().compareTo(settle) >= 0));

        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(this.connection::healthy));

        // The rest of the network has been writing to this Redis all along: nothing to wait for.
        Assertions.assertTrue(new RedisPresence(this.connection, 60, settle).settled());
        Assertions.assertFalse(new RedisPresence(this.connection, 60, Duration.ofHours(1)).settled());
    }

    @Test
    void theUptimeIsReadFromWhatRedisSaysAboutItselfAndIsNothingWhenItIsNotThere() {
        Assertions.assertEquals(Optional.of(Duration.ofSeconds(1234)), RedisConnection.uptimeIn(
                "# Server\r\nredis_version:7.4.0\r\nuptime_in_seconds:1234\r\nuptime_in_days:0\r\n"));
        // A Redis that has only just started says so, which is not the same as saying nothing.
        Assertions.assertEquals(Optional.of(Duration.ZERO), RedisConnection.uptimeIn("uptime_in_seconds:0\r\n"));
        Assertions.assertEquals(Optional.empty(), RedisConnection.uptimeIn("# Server\r\nredis_version:7.4.0\r\n"));
        Assertions.assertEquals(Optional.empty(), RedisConnection.uptimeIn("uptime_in_seconds:soon\r\n"));
    }

    @Test
    void aJoinThatCannotReachRedisSaysSoAndTheOtherWritesPassOverIt() {
        // Nothing listens on port 1, so every command fails at once.
        NetworkSettings nowhere = new NetworkSettings("lobby", "redis://localhost:1", "", "",
                Map.of("lobby", new ServerAddress("localhost", 25565)));
        try (RedisConnection unreachable = new RedisConnection(nowhere, this.executor, Logger.getLogger("test"))) {
            RedisPresence presence = new RedisPresence(unreachable, 60);
            Map<UUID, PresenceEntry> joining = Map.of(UUID.randomUUID(), FakePresence.entryOn("lobby"));

            // So that the writer keeps the join and tries it again.
            Assertions.assertFalse(presence.touchAll(joining));
            presence.refreshAll("lobby", joining);
            presence.removeFrom("lobby", joining.keySet());
        }
        Assertions.assertTrue(new RedisPresence(this.connection, 60)
                .touchAll(Map.of(UUID.randomUUID(), FakePresence.entryOn("lobby"))));
    }

    @Test
    void aJoinRedisRefusesIsThrownNotReportedAsWritten() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        Map<UUID, PresenceEntry> joining = Map.of(UUID.randomUUID(), FakePresence.entryOn("lobby"));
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

        touch(presence, player, entry);
        Assertions.assertEquals(Optional.of(entry), presence.of(player));

        presence.removeFrom("lobby", List.of(player));
        Assertions.assertEquals(Optional.empty(), presence.of(player));
    }

    @Test
    void ofAllReturnsOnlyPresentPlayers() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID present = UUID.randomUUID();
        PresenceEntry entry = FakePresence.entryOn("survival");
        touch(presence, present, entry);

        Assertions.assertEquals(Map.of(present, entry), presence.ofAll(List.of(present, UUID.randomUUID())));
        Assertions.assertEquals(Map.of(), presence.ofAll(List.of()));
    }

    @Test
    void whereTellsAMissingPlayerFromOneNotReportedYet() {
        RedisPresence settled = new RedisPresence(this.connection, 60, Duration.ZERO);
        RedisPresence settling = new RedisPresence(this.connection, 60, Duration.ofHours(1));
        UUID present = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        PresenceEntry entry = FakePresence.entryOn("survival");
        touch(settled, present, entry);
        // Not connected yet: nothing is known about anyone, listed or not.
        Assertions.assertEquals(new Whereabouts.Unknown(), settled.where(present));

        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(settled::settled));

        Assertions.assertEquals(Map.of(present, new Whereabouts.Present(entry), missing, new Whereabouts.Absent()),
                settled.whereAll(List.of(present, missing)));
        Assertions.assertEquals(Map.of(present, new Whereabouts.Present(entry), missing, new Whereabouts.Unknown()),
                settling.whereAll(List.of(present, missing)));
        Assertions.assertEquals(new Whereabouts.Absent(), settled.where(missing));
        Assertions.assertEquals(Map.of(), settled.whereAll(List.of()));
    }

    @Test
    void aReadRedisRefusesIsUnknownNotAbsentEvenOncePresenceHasSettled() {
        RedisPresence presence = new RedisPresence(this.connection, 60, Duration.ZERO);
        UUID present = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        touch(presence, present, FakePresence.entryOn("survival"));
        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(presence::settled));
        // Redis answers, and refuses the read: this user may not run it.
        whileRedisRefuses("mget", () -> {
            Assertions.assertTrue(presence.settled());
            Assertions.assertEquals(Optional.empty(), presence.read(List.of(present, missing)));
            Assertions.assertEquals(new Whereabouts.Unknown(), presence.where(missing));
            Assertions.assertEquals(Map.of(present, new Whereabouts.Unknown(), missing, new Whereabouts.Unknown()),
                    presence.whereAll(List.of(present, missing)));
            // For "who is here", a read that failed still lists nobody.
            Assertions.assertEquals(Map.of(), presence.ofAll(List.of(present)));
            Assertions.assertEquals(Optional.empty(), presence.of(present));
        });
        Assertions.assertEquals(new Whereabouts.Absent(), presence.where(missing));
    }

    @Test
    void aReadThatCannotReachRedisSaysSo() {
        // Nothing listens on port 1, so every command fails at once.
        NetworkSettings nowhere = new NetworkSettings("lobby", "redis://localhost:1", "", "",
                Map.of("lobby", new ServerAddress("localhost", 25565)));
        try (RedisConnection unreachable = new RedisConnection(nowhere, this.executor, Logger.getLogger("test"))) {
            RedisPresence presence = new RedisPresence(unreachable, 60, Duration.ZERO);
            UUID player = UUID.randomUUID();

            Assertions.assertEquals(Optional.empty(), presence.read(List.of(player)));
            Assertions.assertEquals(Map.of(), presence.ofAll(List.of(player)));
            Assertions.assertEquals(new Whereabouts.Unknown(), presence.where(player));
            Assertions.assertEquals(Optional.empty(), presence.readAll());
            Assertions.assertEquals(Map.of(), presence.all());
            Assertions.assertFalse(presence.knownUnstaffed());
        }
    }

    @Test
    void anEntryExpiresAfterItsTimeToLive() throws InterruptedException {
        RedisPresence presence = new RedisPresence(this.connection, 1);
        UUID player = UUID.randomUUID();
        touch(presence, player, FakePresence.entryOn("lobby"));

        Thread.sleep(1500);

        Assertions.assertEquals(Optional.empty(), presence.of(player));
    }

    @Test
    void theNetworkIsKnownToBeUnstaffedOnlyOncePresenceHasSettledAndNobodyOnItIsStaffOnDuty() {
        RedisPresence presence = new RedisPresence(this.connection, 60, Duration.ZERO);
        RedisPresence settling = new RedisPresence(this.connection, 60, Duration.ofHours(1));
        // Not connected yet: nothing is known.
        Assertions.assertFalse(presence.knownUnstaffed());
        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(presence::settled));
        Assertions.assertTrue(presence.knownUnstaffed());

        // Players and staff who are off duty do not count.
        touch(presence, UUID.randomUUID(), FakePresence.entryOn("lobby"));
        touch(presence, UUID.randomUUID(), new PresenceEntry("lobby", true, Optional.empty(), false));
        Assertions.assertTrue(presence.knownUnstaffed());
        // Just reconnected: the staff on other servers may not have been reported again yet.
        Assertions.assertFalse(settling.knownUnstaffed());

        touch(presence, UUID.randomUUID(), new PresenceEntry("survival", true, Optional.empty(), true));
        Assertions.assertFalse(presence.knownUnstaffed());
    }

    @Test
    void readingEveryoneSaysSoWhenRedisRefusesEitherStepAndThatIsNotAnUnstaffedNetwork() {
        RedisPresence presence = new RedisPresence(this.connection, 60, Duration.ZERO);
        UUID player = UUID.randomUUID();
        PresenceEntry entry = FakePresence.entryOn("survival");
        touch(presence, player, entry);
        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(presence::settled));
        Assertions.assertEquals(Optional.of(Map.of(player, entry)), presence.readAll());
        Assertions.assertTrue(presence.knownUnstaffed());

        // Redis answers, and refuses a step of the read: this user may not run it.
        for (String command : List.of("scan", "mget")) {
            whileRedisRefuses(command, () -> {
                Assertions.assertTrue(presence.settled(), command);
                Assertions.assertEquals(Optional.empty(), presence.readAll(), command);
                // For "who is here", a read that failed still lists nobody.
                Assertions.assertEquals(Map.of(), presence.all(), command);
                Assertions.assertFalse(presence.knownUnstaffed(), command);
            });
        }
        Assertions.assertEquals(Optional.of(Map.of(player, entry)), presence.readAll());
        Assertions.assertTrue(presence.knownUnstaffed());
    }

    @Test
    void readingEveryoneOnAnEmptyNetworkIsAnAnswerNotAFailure() {
        RedisPresence presence = new RedisPresence(this.connection, 60);

        Assertions.assertEquals(Optional.of(Map.of()), presence.readAll());
    }

    @Test
    void removingFromAServerLeavesAnEntryAnotherServerHasSinceWritten() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID switched = UUID.randomUUID();
        UUID left = UUID.randomUUID();
        PresenceEntry onSurvival = FakePresence.entryOn("survival");
        // The player switched to survival, whose join was written before lobby's quit.
        touch(presence, switched, onSurvival);
        touch(presence, left, FakePresence.entryOn("lobby"));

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
        PresenceEntry freshEntry = FakePresence.entryOn("lobby");
        PresenceEntry offDuty = new PresenceEntry("lobby", true, Optional.of("helper"), false);
        touch(presence, known, new PresenceEntry("lobby", true, Optional.of("helper"), true));

        presence.refreshAll("lobby", Map.of(fresh, freshEntry, known, offDuty));
        presence.refreshAll("lobby", Map.of());

        Assertions.assertEquals(Map.of(fresh, freshEntry, known, offDuty), presence.all());
        Assertions.assertTrue(this.connection.client().ttl("tickers:presence:" + fresh) > 0);
    }

    @Test
    void aRefreshDoesNotTakeAPlayerAnotherServerHasSinceClaimed() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID switched = UUID.randomUUID();
        PresenceEntry onSurvival = FakePresence.entryOn("survival");
        // The player joined survival after lobby read its players for this heartbeat.
        touch(presence, switched, onSurvival);

        presence.refreshAll("lobby", Map.of(switched, FakePresence.entryOn("lobby")));

        Assertions.assertEquals(Optional.of(onSurvival), presence.of(switched));
    }

    @Test
    void aRefreshOfSeveralPlayersGivesEachTheirOwnEntry() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        Map<UUID, PresenceEntry> lobby = new LinkedHashMap<>();
        UUID elsewhere = UUID.randomUUID();
        touch(presence, elsewhere, FakePresence.entryOn("survival"));
        for (String tier : List.of("helper", "moderator", "admin", "owner")) {
            lobby.put(UUID.randomUUID(), new PresenceEntry("lobby", true, Optional.of(tier), true));
        }
        Map<UUID, PresenceEntry> refreshed = new LinkedHashMap<>(lobby);
        // In the middle, so a slip in lining entries up with keys would show on the players after it.
        refreshed.put(elsewhere, FakePresence.entryOn("lobby"));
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
        PresenceEntry entry = FakePresence.entryOn("lobby");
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
        touch(presence, other, FakePresence.entryOn("lobby"));

        presence.removeFrom("lobby", List.of(corrupt, other));

        Assertions.assertEquals(Optional.empty(), presence.of(other));
        Assertions.assertEquals("not json", this.connection.client().get("tickers:presence:" + corrupt));
    }

    @Test
    void severalPlayersTouchedAtOnceEachGetTheirEntryWhateverWasThereBefore() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID arriving = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        PresenceEntry lobby = FakePresence.entryOn("lobby");
        touch(presence, arriving, FakePresence.entryOn("survival"));

        presence.touchAll(Map.of(arriving, lobby, fresh, lobby));
        presence.touchAll(Map.of());

        Assertions.assertEquals(Map.of(arriving, lobby, fresh, lobby), presence.all());
        Assertions.assertTrue(this.connection.client().ttl("tickers:presence:" + fresh) > 0);
    }

    @Test
    void aRefreshRenewsTheTimeAnEntryHasLeft() {
        RedisPresence presence = new RedisPresence(this.connection, 60);
        UUID player = UUID.randomUUID();
        PresenceEntry entry = FakePresence.entryOn("lobby");
        touch(presence, player, entry);
        this.connection.client().expire("tickers:presence:" + player, 5);

        presence.refreshAll("lobby", Map.of(player, entry));

        Assertions.assertTrue(this.connection.client().ttl("tickers:presence:" + player) > 5);
    }

    private static void touch(@NotNull Presence presence, @NotNull UUID player, @NotNull PresenceEntry entry) {
        presence.touchAll(Map.of(player, entry));
    }

    /** Redis answers, and refuses one command for as long as the checks run: this user may not run it. */
    @SuppressWarnings("deprecation")
    private void whileRedisRefuses(@NotNull String command, @NotNull Runnable checks) {
        this.connection.client().sendCommand(Protocol.Command.ACL, "SETUSER", "default", "-" + command);
        try {
            checks.run();
        } finally {
            this.connection.client().sendCommand(Protocol.Command.ACL, "SETUSER", "default", "+" + command);
        }
    }
}
