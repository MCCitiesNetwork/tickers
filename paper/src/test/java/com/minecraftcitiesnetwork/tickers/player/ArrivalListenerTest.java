package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import com.minecraftcitiesnetwork.tickers.network.FakeArrivals;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ArrivalListenerTest {

    private final FakeArrivals arrivals = new FakeArrivals();
    private final FakeMoveTarget target = new FakeMoveTarget();
    private final RecordingLog log = new RecordingLog();
    private final UUID staff = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    /** The tickets the arriving staff member is handling. */
    private final Set<Long> handling = new HashSet<>(Set.of(7L));
    /** The return points that were forgotten because their staff member got back to them. */
    private final List<Map.Entry<UUID, Place>> forgotten = new ArrayList<>();
    private static final Place BACK = new Place("lobby", "world", 1.5, 64, -3.5, 90f, 0f);
    /** The places saved as where the arriving staff member was before their ticket. */
    private final Set<Place> saved = new HashSet<>(Set.of(BACK));

    @BeforeEach
    void setUp() {
        this.target.local.add(this.staff);
    }

    private void forget(@NotNull UUID player, @NotNull Place place) {
        this.forgotten.add(Map.entry(player, place));
    }

    private @NotNull ArrivalListener listener(@NotNull Arrivals source) {
        return new ArrivalListener(source, this.target, "lobby",
                (player, ticketId) -> CompletableFuture.completedFuture(this.handling.contains(ticketId)),
                (player, place) -> this.saved.contains(place), this::forget, Runnable::run, Runnable::run,
                this.log.logger());
    }

    @Test
    void anArrivingStaffMemberIsTakenToTheOwnerOrThePlaceOnce() {
        this.target.local.add(this.owner);
        ArrivalListener listener = listener(this.arrivals);
        this.arrivals.put(this.staff, new Arrival.ToPlayer(7, this.owner));

        listener.arrived(this.staff);
        listener.arrived(this.staff);

        Assertions.assertEquals(List.of("teleport " + this.staff + " to player " + this.owner), this.target.done);
        this.arrivals.put(this.staff, new Arrival.ToPlace(BACK));
        listener.arrived(this.staff);
        Assertions.assertEquals(2, this.target.done.size());
    }

    @Test
    void anArrivalWhoseOwnerHasLeftThisServerDoesNothing() {
        this.arrivals.put(this.staff, new Arrival.ToPlayer(7, this.owner));

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
    }

    @Test
    void aStaffMemberSentToAnOwnerWhoseTicketIsNoLongerTheirsStaysWhereTheyJoined() {
        // They dropped the ticket, or it was closed, between being sent and arriving.
        this.handling.clear();
        this.target.local.add(this.owner);
        this.arrivals.put(this.staff, new Arrival.ToPlayer(7, this.owner));

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.arrivals.waiting.isEmpty());
    }

    @Test
    void whenTheDatabaseCannotSayWhetherTheTicketIsStillTheirsTheyAreTakenToItsOwner() {
        // Their destination has been read, and so removed, by now: dropped here it would be lost.
        this.target.local.add(this.owner);
        this.arrivals.put(this.staff, new Arrival.ToPlayer(7, this.owner));
        ArrivalListener listener = new ArrivalListener(this.arrivals, this.target, "lobby",
                (player, ticketId) -> CompletableFuture.failedFuture(new IllegalStateException("database down")),
                (player, place) -> true, this::forget, Runnable::run, Runnable::run, this.log.logger());

        listener.arrived(this.staff);

        Assertions.assertEquals(List.of("teleport " + this.staff + " to player " + this.owner), this.target.done);
    }

    @Test
    void arrivingBackWhereTheyWereForgetsThatPlaceAndNoOther() {
        this.arrivals.put(this.staff, new Arrival.ToPlace(BACK));

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertEquals(1, this.target.done.size());
        // By the place, not by the staff member: they may have saved a newer one since they were sent.
        Assertions.assertEquals(List.of(Map.entry(this.staff, BACK)), this.forgotten);
    }

    @Test
    void aWayBackLeftOverFromBeforeTheyTookAnotherTicketTakesThemNowhere() {
        // Sent back, their client never connected. Since then a new ticket forgot that place and saved another.
        this.arrivals.put(this.staff, new Arrival.ToPlace(BACK));
        this.saved.clear();
        this.saved.add(new Place("lobby", "world", 500, 70, 500, 0f, 0f));

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.forgotten.isEmpty());
    }

    @Test
    void whenTheDatabaseCannotSayWhetherThePlaceIsStillSavedTheyAreTakenToIt() {
        this.arrivals.put(this.staff, new Arrival.ToPlace(BACK));
        ArrivalListener listener = new ArrivalListener(this.arrivals, this.target, "lobby",
                (player, ticketId) -> CompletableFuture.completedFuture(true), (player, place) -> {
            throw new IllegalStateException("database down");
        }, this::forget, Runnable::run, Runnable::run, this.log.logger());

        listener.arrived(this.staff);

        Assertions.assertEquals(1, this.target.done.size());
    }

    @Test
    void aStaffMemberWhoLeftAgainBeforeTheyCouldBeTakenBackKeepsTheirReturnPoint() {
        this.arrivals.put(this.staff, new Arrival.ToPlace(BACK));
        this.target.local.remove(this.staff);

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.forgotten.isEmpty());
    }

    @Test
    void aPlaceWhoseWorldHasGoneIsForgottenSinceItCannotBeOfferedAgain() {
        this.arrivals.put(this.staff, new Arrival.ToPlace(BACK));
        this.target.missingWorlds.add("world");

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertEquals(List.of(Map.entry(this.staff, BACK)), this.forgotten);
    }

    @Test
    void aPlaceOnAnotherServerIsNotUsedOnThisOne() {
        // A destination left over from a move they did not finish; this server may have a world of the same name.
        this.arrivals.put(this.staff, new Arrival.ToPlace(new Place("survival", "world", 1.5, 64, -3.5, 90f, 0f)));

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
        // They did not get back, so they still have somewhere to go back to.
        Assertions.assertTrue(this.forgotten.isEmpty());
    }

    @Test
    void aPlayerNobodySentAnywhereStaysWhereTheyJoined() {
        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertTrue(this.log.records().isEmpty());
    }

    @Test
    void anArrivalThatCannotBeLookedUpIsLoggedAndThePlayerStaysWhereTheyJoined() {
        IllegalStateException broken = new IllegalStateException("could not read the arrival");
        Arrivals failing = new Arrivals() {
            @Override
            public boolean put(@NotNull UUID mover, @NotNull Arrival arrival) {
                return true;
            }

            @Override
            public @NotNull Optional<Arrival> take(@NotNull UUID mover) {
                throw broken;
            }
        };

        listener(failing).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void aTeleportThatFailsIsLogged() {
        this.arrivals.put(this.staff, new Arrival.ToPlayer(7, this.owner));
        IllegalStateException broken = new IllegalStateException("world unloaded");
        this.handling.add(7L);
        ArrivalListener listener = new ArrivalListener(this.arrivals, this.target, "lobby",
                (player, ticketId) -> CompletableFuture.completedFuture(true), (player, place) -> true,
                this::forget, Runnable::run, task -> {
            throw broken;
        }, this.log.logger());

        listener.arrived(this.staff);

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }
}
