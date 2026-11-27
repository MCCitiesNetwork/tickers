package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedFailure;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ServerAddress;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.FakeArrivals;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.ReturnPointStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.logging.Level;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MoverTest extends AbstractDatabaseTest {

    private static final Place HERE = new Place("lobby", "world", 10.5, 64, -20.5, 90f, 0f);

    private final FakePresence presence = new FakePresence();
    private final FakeArrivals arrivals = new FakeArrivals();
    private final FakeMoveTarget target = new FakeMoveTarget();
    private final NetworkSettings network = new NetworkSettings("lobby", "redis://localhost", "", "",
            Map.of("lobby", new ServerAddress("lobby.example", 25565),
                    "survival", new ServerAddress("survival.example", 25566)));
    private final UUID staff = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final RecordingLog log = new RecordingLog();
    private ReturnPointStore points;
    private Mover mover;
    private ReturnService returns;

    @BeforeEach
    void setUp() {
        this.points = new ReturnPointStore(database);
        Clock clock = Clock.fixed(Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC);
        this.mover = new Mover(this.presence, this.arrivals, this.points, this.network, this.target, clock,
                Runnable::run, Runnable::run, this.log.logger());
        this.returns = new ReturnService(this.arrivals, this.points, this.network, this.target, Runnable::run,
                Runnable::run, this.log.logger());
        this.target.places.put(this.staff, HERE);
        this.target.local.add(this.staff);
    }

    @Test
    void anOwnerOnThisServerIsTeleportedToDirectlyAndWhereTheStaffMemberStoodIsRemembered() {
        this.target.local.add(this.owner);

        MoveResult result = this.mover.moveTo(this.staff, this.owner, 7).join();

        Assertions.assertEquals(new MoveResult.Teleported(), result);
        Assertions.assertEquals(List.of("teleport " + this.staff + " to player " + this.owner), this.target.done);
        Assertions.assertEquals(Optional.of(HERE), this.points.find(this.staff));
        Assertions.assertTrue(this.arrivals.waiting.isEmpty());
    }

    @Test
    void anOwnerElsewhereSavesAReturnPointWritesAnArrivalAndTransfers() {
        this.presence.online(this.owner, "survival");

        MoveResult result = this.mover.moveTo(this.staff, this.owner, 7).join();

        Assertions.assertEquals(new MoveResult.Transferring("survival"), result);
        Assertions.assertEquals(List.of("transfer " + this.staff + " to survival.example:25566"), this.target.done);
        Assertions.assertEquals(Map.of(this.staff, new Arrival.ToPlayer(7, this.owner)), this.arrivals.waiting);
        Assertions.assertEquals(Optional.of(HERE), this.points.find(this.staff));
    }

    @Test
    void aSecondMoveForTheSameTicketKeepsTheFirstReturnPoint() {
        this.target.local.add(this.owner);
        this.mover.moveTo(this.staff, this.owner, 7).join();
        this.target.places.put(this.staff, new Place("lobby", "world", 500, 70, 500, 0f, 0f));

        this.mover.moveTo(this.staff, this.owner, 7).join();

        Assertions.assertEquals(Optional.of(HERE), this.points.find(this.staff));
    }

    @Test
    void aServerMissingFromNetworkYmlIsUnknownServerAndNothingMoves() {
        this.presence.online(this.owner, "creative");

        Assertions.assertEquals(new MoveResult.UnknownServer("creative"),
                this.mover.moveTo(this.staff, this.owner, 7).join());
        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.arrivals.waiting.isEmpty());
        Assertions.assertTrue(this.points.find(this.staff).isEmpty());
    }

    @Test
    void anOfflineOwnerIsOwnerOffline() {
        Assertions.assertEquals(new MoveResult.OwnerOffline(), this.mover.moveTo(this.staff, this.owner, 7).join());
        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.points.find(this.staff).isEmpty());
    }

    @Test
    void whenPresenceCannotBeReadTheStaffMemberIsToldTheOwnerCannotBeFoundNotThatTheyAreOffline() {
        this.presence.healthy = false;

        Assertions.assertEquals(new MoveResult.Unavailable(), this.mover.moveTo(this.staff, this.owner, 7).join());
    }

    @Test
    void justAfterRedisComesBackAnOwnerWhoCannotBeFoundIsNotCalledOffline() {
        // Presence is readable again but still empty: no server has reported its players yet.
        this.presence.settled = false;

        Assertions.assertEquals(new MoveResult.Unavailable(), this.mover.moveTo(this.staff, this.owner, 7).join());
    }

    @Test
    void whenTheDestinationCannotBeHandedOverNothingIsSavedAndNobodyIsSent() {
        this.presence.online(this.owner, "survival");
        this.arrivals.reachable = false;

        Assertions.assertEquals(new MoveResult.Unavailable(), this.mover.moveTo(this.staff, this.owner, 7).join());

        // Sent anyway, they would arrive at the other server's spawn with nowhere to go back to.
        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.points.find(this.staff).isEmpty());
    }

    @Test
    void aDestinationRedisRefusesToTakeIsLoggedAndNobodyIsSent() {
        this.presence.online(this.owner, "survival");
        IllegalStateException refused = new IllegalStateException("NOAUTH");
        this.arrivals.beforeUse = () -> {
            throw refused;
        };

        CompletionException thrown = Assertions.assertThrows(CompletionException.class,
                () -> this.mover.moveTo(this.staff, this.owner, 7).join());

        Assertions.assertInstanceOf(LoggedFailure.class, thrown.getCause());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(refused, this.log.records().getFirst().getThrown());
        Assertions.assertTrue(this.target.done.isEmpty());
    }

    @Test
    void aWayBackRedisRefusesToTakeIsLoggedAndTheReturnPointIsKept() {
        Place survival = new Place("survival", "world", 1, 2, 3, 4f, 5f);
        this.points.saveIfAbsent(this.staff, survival, Instant.parse("2026-11-21T12:00:00Z"));
        this.arrivals.beforeUse = () -> {
            throw new IllegalStateException("NOAUTH");
        };

        CompletionException thrown = Assertions.assertThrows(CompletionException.class,
                () -> this.returns.returnBack(this.staff).join());

        Assertions.assertInstanceOf(LoggedFailure.class, thrown.getCause());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertEquals(Optional.of(survival), this.points.find(this.staff));
    }

    @Test
    void aStaffMemberWhoLeftBeforeTheyCouldBeSentIsNotSent() {
        this.presence.online(this.owner, "survival");
        this.target.local.remove(this.staff);

        this.mover.moveTo(this.staff, this.owner, 7).join();

        Assertions.assertTrue(this.target.done.isEmpty());
    }

    // --- returning

    @Test
    void whenTheWayBackCannotBeHandedOverTheReturnPointIsKept() {
        Place survival = new Place("survival", "world", 1, 2, 3, 4f, 5f);
        this.points.saveIfAbsent(this.staff, survival, Instant.parse("2026-11-21T12:00:00Z"));
        this.arrivals.reachable = false;

        Assertions.assertEquals(new ReturnResult.Unavailable(), this.returns.returnBack(this.staff).join());

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertEquals(Optional.of(survival), this.points.find(this.staff));
    }

    @Test
    void aStaffMemberWhoLeftBeforeTheyCouldBeTakenBackKeepsTheirReturnPoint() {
        Place survival = new Place("survival", "world", 1, 2, 3, 4f, 5f);
        this.points.saveIfAbsent(this.staff, survival, Instant.parse("2026-11-21T12:00:00Z"));
        this.target.local.remove(this.staff);

        this.returns.returnBack(this.staff).join();

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertEquals(Optional.of(survival), this.points.find(this.staff));
    }

    @Test
    void forgettingAReturnPointAlsoDropsADestinationLeftOverFromAReturnTheyNeverFinished() {
        Place survival = new Place("survival", "world", 1, 2, 3, 4f, 5f);
        this.points.saveIfAbsent(this.staff, survival, Instant.parse("2026-11-21T12:00:00Z"));
        // Their client never connected to the other server, so the destination is still waiting there.
        this.returns.returnBack(this.staff).join();
        Assertions.assertFalse(this.arrivals.waiting.isEmpty());

        // A new ticket starts.
        this.returns.forget(this.staff).join();

        Assertions.assertTrue(this.points.find(this.staff).isEmpty());
        // Left there, going to that server within the minute would take them to the old place.
        Assertions.assertTrue(this.arrivals.waiting.isEmpty());
    }

    @Test
    void returningOnTheSameServerTeleportsBackAndForgetsThePoint() {
        this.target.local.add(this.owner);
        this.mover.moveTo(this.staff, this.owner, 7).join();
        this.target.done.clear();

        Assertions.assertTrue(this.returns.hasReturnPoint(this.staff).join());
        Assertions.assertEquals(new ReturnResult.Returned(), this.returns.returnBack(this.staff).join());

        Assertions.assertEquals(List.of("teleport " + this.staff + " to world 10.5"), this.target.done);
        Assertions.assertFalse(this.returns.hasReturnPoint(this.staff).join());
        Assertions.assertEquals(new ReturnResult.NoReturnPoint(), this.returns.returnBack(this.staff).join());
    }

    @Test
    void returningToAnotherServerWritesAnArrivalAtThePlaceAndTransfers() {
        Place survival = new Place("survival", "world", 1, 2, 3, 4f, 5f);
        this.points.saveIfAbsent(this.staff, survival, Instant.parse("2026-11-21T12:00:00Z"));

        Assertions.assertEquals(new ReturnResult.Transferring("survival"), this.returns.returnBack(this.staff).join());

        Assertions.assertEquals(Map.of(this.staff, new Arrival.ToPlace(survival)), this.arrivals.waiting);
        Assertions.assertEquals(List.of("transfer " + this.staff + " to survival.example:25566"), this.target.done);
        // Kept until they arrive: sending them is not the same as their getting there.
        Assertions.assertEquals(Optional.of(survival), this.points.find(this.staff));
    }

    @Test
    void aReturnPointWhoseWorldIsGoneSaysSoAndIsForgotten() {
        this.points.saveIfAbsent(this.staff, HERE, Instant.parse("2026-11-21T12:00:00Z"));
        this.target.missingWorlds.add("world");

        Assertions.assertEquals(new ReturnResult.PlaceGone(), this.returns.returnBack(this.staff).join());
        Assertions.assertTrue(this.points.find(this.staff).isEmpty());
    }
}
