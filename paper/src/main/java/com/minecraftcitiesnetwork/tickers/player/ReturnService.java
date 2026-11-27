package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ServerAddress;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import com.minecraftcitiesnetwork.tickers.storage.ReturnPointStore;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Takes a staff member back to where they were before a ticket moved them. They are only ever
 * offered this, never moved back on their own. The saved place is forgotten once used.
 */
public final class ReturnService {

    private final Arrivals arrivals;
    private final ReturnPointStore returnPoints;
    private final NetworkSettings network;
    private final MoveTarget target;
    private final Executor ioExecutor;
    private final Executor mainThread;
    private final LoggedTasks tasks;

    public ReturnService(@NotNull Arrivals arrivals, @NotNull ReturnPointStore returnPoints,
                         @NotNull NetworkSettings network, @NotNull MoveTarget target, @NotNull Executor ioExecutor,
                         @NotNull Executor mainThread, @NotNull Logger logger) {
        this.arrivals = arrivals;
        this.returnPoints = returnPoints;
        this.network = network;
        this.target = target;
        this.ioExecutor = ioExecutor;
        this.mainThread = mainThread;
        this.tasks = new LoggedTasks(ioExecutor, logger);
    }

    /** Whether there is somewhere to go back to, which decides whether the offer is shown. */
    public @NotNull CompletableFuture<Boolean> hasReturnPoint(@NotNull UUID staff) {
        return CompletableFuture.supplyAsync(() -> this.returnPoints.find(staff).isPresent(), this.ioExecutor);
    }

    /**
     * Forgets the saved place, because a new ticket is starting and it belongs to an earlier one.
     * A way back they were sent on and never finished is dropped with it: left waiting, it would
     * take them to the old place if they reached that server within the minute.
     */
    public @NotNull CompletableFuture<Void> forget(@NotNull UUID staff) {
        return CompletableFuture.runAsync(() -> {
            this.returnPoints.clear(staff);
            this.arrivals.remove(staff);
        }, this.ioExecutor);
    }

    /** The future completes on the main thread. */
    public @NotNull CompletableFuture<ReturnResult> returnBack(@NotNull UUID staff) {
        return CompletableFuture.supplyAsync(() -> prepare(staff), this.ioExecutor)
                .thenApplyAsync(prepared -> finish(staff, prepared), this.mainThread);
    }

    private @NotNull Prepared prepare(@NotNull UUID staff) {
        Optional<Place> saved = this.returnPoints.find(staff);
        if (saved.isEmpty()) {
            return new Prepared(new ReturnResult.NoReturnPoint(), Optional.empty(), Optional.empty());
        }
        Place place = saved.get();
        if (place.server().equals(this.network.serverId())) {
            return new Prepared(new ReturnResult.Returned(), Optional.of(place), Optional.empty());
        }
        ServerAddress address = this.network.servers().get(place.server());
        if (address == null) {
            // A place that cannot be reached is not worth offering again.
            this.returnPoints.clear(staff);
            return new Prepared(new ReturnResult.UnknownServer(place.server()), Optional.empty(), Optional.empty());
        }
        if (!this.arrivals.put(staff, new Arrival.ToPlace(place))) {
            return new Prepared(new ReturnResult.Unavailable(), Optional.empty(), Optional.empty());
        }
        return new Prepared(new ReturnResult.Transferring(place.server()), Optional.empty(), Optional.of(address));
    }

    /**
     * Main thread. A return point on this server is forgotten as they are taken to it. One on
     * another server is forgotten there, when they arrive: sending them is not their getting there.
     */
    private @NotNull ReturnResult finish(@NotNull UUID staff, @NotNull Prepared prepared) {
        if (!this.target.isLocal(staff)) {
            // They left while this was being prepared, and keep their return point.
            return prepared.result();
        }
        if (prepared.here().isPresent()) {
            // Whether or not its world still exists: a place that cannot be reached is not worth offering again.
            this.tasks.run("forget a used return point", () -> this.returnPoints.clear(staff));
            if (!this.target.teleportToPlace(staff, prepared.here().get())) {
                return new ReturnResult.PlaceGone();
            }
        }
        prepared.address().ifPresent(address -> this.target.transfer(staff, address.host(), address.port()));
        return prepared.result();
    }

    /**
     * @param here    the place to teleport to on this server, when it is here
     * @param address the server to send the player to, when it is elsewhere
     */
    private record Prepared(@NotNull ReturnResult result, @NotNull Optional<Place> here,
                            @NotNull Optional<ServerAddress> address) {
    }
}
