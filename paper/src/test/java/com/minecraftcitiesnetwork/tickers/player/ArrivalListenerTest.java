package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import com.minecraftcitiesnetwork.tickers.network.FakeArrivals;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ArrivalListenerTest {

    private final FakeArrivals arrivals = new FakeArrivals();
    private final FakeMoveTarget target = new FakeMoveTarget();
    private final RecordingLog log = new RecordingLog();
    private final UUID staff = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();

    private @NotNull ArrivalListener listener(@NotNull Arrivals source) {
        return new ArrivalListener(source, this.target, "lobby", Runnable::run, Runnable::run, this.log.logger());
    }

    @Test
    void anArrivingStaffMemberIsTakenToTheOwnerOrThePlaceOnce() {
        this.target.local.add(this.owner);
        ArrivalListener listener = listener(this.arrivals);
        this.arrivals.put(this.staff, new Arrival.ToPlayer(7, this.owner));

        listener.arrived(this.staff);
        listener.arrived(this.staff);

        Assertions.assertEquals(List.of("teleport " + this.staff + " to player " + this.owner), this.target.done);
        this.arrivals.put(this.staff, new Arrival.ToPlace(new Place("lobby", "world", 1.5, 64, -3.5, 90f, 0f)));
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
    void aPlaceOnAnotherServerIsNotUsedOnThisOne() {
        // A destination left over from a move they did not finish; this server may have a world of the same name.
        this.arrivals.put(this.staff, new Arrival.ToPlace(new Place("survival", "world", 1.5, 64, -3.5, 90f, 0f)));

        listener(this.arrivals).arrived(this.staff);

        Assertions.assertTrue(this.target.done.isEmpty());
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
        ArrivalListener listener = new ArrivalListener(this.arrivals, this.target, "lobby", Runnable::run, task -> {
            throw broken;
        }, this.log.logger());

        listener.arrived(this.staff);

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }
}
