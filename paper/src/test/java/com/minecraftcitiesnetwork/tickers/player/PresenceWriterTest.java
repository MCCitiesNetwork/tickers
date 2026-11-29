package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PresenceWriterTest {

    private final FakePresence presence = new FakePresence();
    private final RecordingLog log = new RecordingLog();
    /** What the pool has been given and not yet run. */
    private final List<Runnable> pool = new ArrayList<>();
    private final PresenceWriter writer = new PresenceWriter(this.presence, "lobby", this.pool::add, this.log.logger());
    private final UUID player = UUID.randomUUID();

    private static @NotNull PresenceEntry on(@NotNull String server) {
        return FakePresence.entryOn(server);
    }

    private void runThePool() {
        while (!this.pool.isEmpty()) {
            this.pool.removeFirst().run();
        }
    }

    @Test
    void aPlayerWhoJoinsIsWrittenAsPresentHere() {
        this.writer.joined(this.player, on("lobby"));
        runThePool();

        Assertions.assertEquals(Optional.of(on("lobby")), this.presence.of(this.player));
    }

    @Test
    void aJoinThatCouldNotBeWrittenIsWrittenWithTheNextHeartbeat() {
        // The server they came from crashed, so nothing else will ever correct its entry.
        this.presence.online(this.player, "survival");
        this.presence.reachable = false;
        this.writer.joined(this.player, on("lobby"));
        runThePool();
        Assertions.assertEquals("survival", this.presence.of(this.player).orElseThrow().server());

        this.presence.reachable = true;
        // A heartbeat alone may not take a player another server holds; the join still waiting may.
        this.writer.refresh(Map.of(this.player, on("lobby")));
        runThePool();

        Assertions.assertEquals("lobby", this.presence.of(this.player).orElseThrow().server());
    }

    @Test
    void aJoinThatCouldNotBeWrittenIsNotTriedAgainAndAgainWithoutAPause() {
        this.presence.reachable = false;
        AtomicInteger writes = new AtomicInteger();
        this.presence.beforeWrite = writes::incrementAndGet;

        this.writer.joined(this.player, on("lobby"));
        runThePool();

        // Each try can wait for a timeout. The next one comes with the next heartbeat.
        Assertions.assertEquals(1, writes.get());
    }

    @Test
    void aPlayerWhoQuitsBeforeTheirJoinCouldBeWrittenIsNotWrittenAsPresent() {
        this.presence.reachable = false;
        this.writer.joined(this.player, on("lobby"));
        runThePool();

        this.presence.reachable = true;
        this.writer.left(this.player);
        runThePool();

        Assertions.assertTrue(this.presence.of(this.player).isEmpty());
    }

    @Test
    void aWriteRedisRefusesIsLoggedOnceAndItsJoinIsKept() {
        IllegalStateException refused = new IllegalStateException("NOAUTH");
        this.presence.beforeWrite = () -> {
            throw refused;
        };
        this.writer.joined(this.player, on("lobby"));
        runThePool();
        this.writer.refresh(Map.of(this.player, on("lobby")));
        runThePool();

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(refused, this.log.records().getFirst().getThrown());

        this.presence.beforeWrite = () -> { };
        this.writer.refresh(Map.of(this.player, on("lobby")));
        runThePool();
        Assertions.assertEquals(Optional.of(on("lobby")), this.presence.of(this.player));
    }

    /** Makes Redis refuse the next write, and only that one. */
    private @NotNull IllegalStateException refuseTheNextWrite() {
        IllegalStateException refused = new IllegalStateException("OOM command not allowed");
        this.presence.beforeWrite = () -> {
            this.presence.beforeWrite = () -> { };
            throw refused;
        };
        return refused;
    }

    @Test
    void aQuitIsStillWrittenWhenRedisRefusesTheJoinsOfItsBatch() {
        UUID leaving = UUID.randomUUID();
        this.presence.online(leaving, "lobby");
        this.writer.joined(this.player, on("lobby"));
        this.writer.left(leaving);
        IllegalStateException refused = refuseTheNextWrite();

        runThePool();

        // Left in presence, they would read as online here, and staff could be sent after them.
        Assertions.assertTrue(this.presence.of(leaving).isEmpty());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(refused, this.log.records().getFirst().getThrown());
    }

    @Test
    void aQuitIsStillWrittenWhenRedisRefusesTheRefreshesOfItsBatch() {
        UUID leaving = UUID.randomUUID();
        this.presence.online(leaving, "lobby");
        this.writer.refresh(Map.of(this.player, on("lobby")));
        this.writer.left(leaving);
        IllegalStateException refused = refuseTheNextWrite();

        runThePool();

        Assertions.assertTrue(this.presence.of(leaving).isEmpty());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(refused, this.log.records().getFirst().getThrown());
    }

    @Test
    void aRefreshIsStillWrittenWhenRedisRefusesTheJoinsOfItsBatch() {
        UUID staying = UUID.randomUUID();
        this.writer.joined(this.player, on("lobby"));
        this.writer.refresh(Map.of(staying, on("lobby")));
        refuseTheNextWrite();

        runThePool();

        Assertions.assertEquals(Optional.of(on("lobby")), this.presence.of(staying));
        // The refused join is kept, and goes out with the next change.
        Assertions.assertTrue(this.presence.of(this.player).isEmpty());
        this.writer.refresh(Map.of(staying, on("lobby")));
        runThePool();
        Assertions.assertEquals(Optional.of(on("lobby")), this.presence.of(this.player));
    }

    @Test
    void aJoinRedisKeepsRefusingIsLoggedOnceThoughTheOtherWritesWork() {
        UUID staying = UUID.randomUUID();
        this.writer.joined(this.player, on("lobby"));
        this.writer.refresh(Map.of(staying, on("lobby")));
        refuseTheNextWrite();
        runThePool();

        // The same join again, refused again, in a batch whose refresh works again.
        this.writer.refresh(Map.of(staying, on("lobby")));
        refuseTheNextWrite();
        runThePool();

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
    }

    @Test
    void aQuitThatCameInWhileAJoinWasFailingIsWrittenWithoutWaitingForAHeartbeat() {
        UUID leaving = UUID.randomUUID();
        this.presence.online(leaving, "lobby");
        this.presence.reachable = false;
        this.writer.joined(this.player, on("lobby"));
        // The last player quits while the join is going out and failing. Redis is back for the next write.
        this.presence.beforeWrite = () -> {
            this.presence.beforeWrite = () -> { };
            this.writer.left(leaving);
            this.writer.left(this.player);
            this.presence.reachable = true;
        };

        runThePool();

        // The server is empty now, so no heartbeat would ever have started it.
        Assertions.assertTrue(this.presence.of(leaving).isEmpty());
    }

    @Test
    void closingWhenRedisRefusesTheRemovalIsLoggedNotThrown() {
        IllegalStateException refused = new IllegalStateException("NOPERM");
        this.presence.beforeWrite = () -> {
            throw refused;
        };

        // Thrown, it would leave the rest of the plugin's shutdown undone.
        this.writer.close(List.of(this.player));

        Assertions.assertSame(refused, this.log.records().getFirst().getThrown());
    }

    @Test
    void aJoinTakesThePlayerFromTheServerTheyWereOn() {
        this.presence.online(this.player, "survival");

        this.writer.joined(this.player, on("lobby"));
        runThePool();

        Assertions.assertEquals("lobby", this.presence.of(this.player).orElseThrow().server());
    }

    @Test
    void aRefreshDoesNotTakeAPlayerAnotherServerHolds() {
        // They switched to survival after this server read its players for the heartbeat.
        this.presence.online(this.player, "survival");

        this.writer.refresh(Map.of(this.player, on("lobby")));
        runThePool();

        Assertions.assertEquals("survival", this.presence.of(this.player).orElseThrow().server());
    }

    @Test
    void aQuitRemovesThePlayerOnlyWhileTheyAreStillRecordedHere() {
        UUID switched = UUID.randomUUID();
        this.presence.online(this.player, "lobby");
        this.presence.online(switched, "survival");

        this.writer.left(this.player);
        this.writer.left(switched);
        runThePool();

        Assertions.assertEquals(Optional.empty(), this.presence.of(this.player));
        Assertions.assertEquals("survival", this.presence.of(switched).orElseThrow().server());
    }

    @Test
    void onlyThePlayersLatestStateIsWrittenSoAQuitCanNeverLandBeforeItsJoin() {
        this.writer.joined(this.player, on("lobby"));
        this.writer.refresh(Map.of(this.player, on("lobby")));
        this.writer.left(this.player);
        AtomicInteger writes = new AtomicInteger();
        this.presence.beforeWrite = writes::incrementAndGet;
        runThePool();

        Assertions.assertEquals(Optional.empty(), this.presence.of(this.player));
        // One removal: the join and the heartbeat it replaced were never sent.
        Assertions.assertEquals(1, writes.get());
    }

    @Test
    void aRefreshReadBeforeAQuitDoesNotBringThePlayerBack() {
        this.presence.online(this.player, "lobby");

        this.writer.left(this.player);
        this.writer.refresh(Map.of(this.player, on("lobby")));
        runThePool();

        Assertions.assertEquals(Optional.empty(), this.presence.of(this.player));
    }

    @Test
    void aRejoinAfterAQuitNotYetWrittenIsAJoin() {
        this.writer.left(this.player);
        this.writer.joined(this.player, on("lobby"));
        runThePool();

        Assertions.assertEquals(Optional.of(on("lobby")), this.presence.of(this.player));
    }

    @Test
    void howeverManyPlayersJoinAtOnceTheyAreWrittenInOneGo() {
        for (int join = 0; join < 100; join++) {
            this.writer.joined(UUID.randomUUID(), on("lobby"));
        }
        AtomicInteger writes = new AtomicInteger();
        this.presence.beforeWrite = writes::incrementAndGet;
        runThePool();

        // With Redis unreachable every write waits for its timeout, so their number must not grow with the players.
        Assertions.assertEquals(1, writes.get());
        Assertions.assertEquals(100, this.presence.all().size());
    }

    @Test
    void aRefreshOnTopOfAJoinNotYetWrittenIsStillAJoin() {
        this.presence.online(this.player, "survival");
        PresenceEntry offDuty = new PresenceEntry("lobby", true, Optional.empty(), false);

        this.writer.joined(this.player, on("lobby"));
        this.writer.refresh(Map.of(this.player, offDuty));
        runThePool();

        Assertions.assertEquals(Optional.of(offDuty), this.presence.of(this.player));
    }

    @Test
    void howeverManyChangesWaitThePoolHoldsOneWrite() {
        for (int change = 0; change < 50; change++) {
            this.writer.joined(UUID.randomUUID(), on("lobby"));
            this.writer.refresh(Map.of(this.player, on("lobby")));
        }

        Assertions.assertEquals(1, this.pool.size());
        runThePool();
        Assertions.assertEquals(51, this.presence.all().size());
    }

    @Test
    void aChangeMadeWhileAWriteIsGoingOutIsWrittenStraightAfterIt() {
        UUID late = UUID.randomUUID();
        this.presence.beforeWrite = () -> {
            this.presence.beforeWrite = () -> { };
            this.writer.joined(late, on("lobby"));
        };

        this.writer.joined(this.player, on("lobby"));
        runThePool();

        Assertions.assertTrue(this.presence.of(late).isPresent());
    }

    @Test
    void aChangeAfterTheWriterHasGoneQuietIsStillWritten() {
        this.writer.joined(this.player, on("lobby"));
        runThePool();
        this.writer.left(this.player);
        runThePool();

        Assertions.assertEquals(Optional.empty(), this.presence.of(this.player));
    }

    @Test
    void aWriteThatFailsUnexpectedlyIsLoggedAndLaterChangesStillGoOut() {
        IllegalStateException broken = new IllegalStateException("unexpected");
        this.presence.beforeWrite = () -> {
            this.presence.beforeWrite = () -> { };
            throw broken;
        };

        this.writer.joined(this.player, on("lobby"));
        runThePool();
        UUID next = UUID.randomUUID();
        this.writer.joined(next, on("lobby"));
        runThePool();

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
        Assertions.assertTrue(this.presence.of(next).isPresent());
    }

    @Test
    void aPoolThatRefusesWorkDoesNotStopLaterChanges() {
        List<Runnable> later = new ArrayList<>();
        boolean[] refusing = {true};
        PresenceWriter flaky = new PresenceWriter(this.presence, "lobby", task -> {
            if (refusing[0]) {
                throw new RejectedExecutionException("shutting down");
            }
            later.add(task);
        }, this.log.logger());

        flaky.joined(this.player, on("lobby"));
        refusing[0] = false;
        UUID next = UUID.randomUUID();
        flaky.joined(next, on("lobby"));

        Assertions.assertEquals(1, later.size());
        later.removeFirst().run();
        // The join the pool refused was kept, and goes out with the next.
        Assertions.assertEquals(Map.of(this.player, on("lobby"), next, on("lobby")), this.presence.all());
    }

    @Test
    void closingRemovesThisServersPlayersAndWritesNothingAfterwards() {
        UUID elsewhere = UUID.randomUUID();
        this.presence.online(this.player, "lobby");
        this.presence.online(elsewhere, "survival");
        // A heartbeat that was waiting when the server stopped.
        this.writer.refresh(Map.of(this.player, on("lobby")));

        this.writer.close(List.of(this.player, elsewhere));
        runThePool();
        this.writer.joined(UUID.randomUUID(), on("lobby"));
        runThePool();

        Assertions.assertEquals(Map.of(elsewhere, on("survival")), this.presence.all());
    }

    @Test
    void closingWhileRedisIsDownDoesNotWaitOnIt() {
        this.presence.online(this.player, "lobby");
        this.presence.healthy = false;
        AtomicInteger writes = new AtomicInteger();
        this.presence.beforeWrite = writes::incrementAndGet;

        this.writer.close(List.of(this.player));

        // Each attempt would block the server's shutdown for a timeout; the entries expire by themselves.
        Assertions.assertEquals(0, writes.get());
    }

    @Test
    void aWriteCutShortByClosingSendsNothingMore() {
        UUID leaving = UUID.randomUUID();
        this.presence.online(leaving, "lobby");
        this.writer.joined(this.player, on("lobby"));
        this.writer.left(leaving);
        // The server stops while the joins of this batch are going out.
        this.presence.beforeWrite = () -> {
            this.presence.beforeWrite = () -> { };
            this.presence.healthy = false;
            this.writer.close(List.of());
            this.presence.healthy = true;
        };

        runThePool();

        Assertions.assertTrue(this.presence.of(leaving).isPresent());
    }
}
