package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ServerAddress;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.storage.ReturnPointStore;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.jetbrains.annotations.NotNull;

/**
 * Takes a staff member to a ticket's owner, wherever on the network the owner is. On this server
 * that is a teleport. On another it is a transfer packet, with the destination left in
 * {@link Arrivals} for that server to act on when they join. No proxy is involved.
 *
 * <p>Before the first move, where the staff member stood is saved, so they can go back.
 */
public final class Mover {

    private final Presence presence;
    private final Arrivals arrivals;
    private final ReturnPointStore returnPoints;
    private final NetworkSettings network;
    private final MoveTarget target;
    private final Clock clock;
    private final Executor ioExecutor;
    private final Executor mainThread;

    public Mover(@NotNull Presence presence, @NotNull Arrivals arrivals, @NotNull ReturnPointStore returnPoints,
                 @NotNull NetworkSettings network, @NotNull MoveTarget target, @NotNull Clock clock,
                 @NotNull Executor ioExecutor, @NotNull Executor mainThread) {
        this.presence = presence;
        this.arrivals = arrivals;
        this.returnPoints = returnPoints;
        this.network = network;
        this.target = target;
        this.clock = clock;
        this.ioExecutor = ioExecutor;
        this.mainThread = mainThread;
    }

    /** Call on the main thread. The future completes on the main thread. */
    public @NotNull CompletableFuture<MoveResult> moveTo(@NotNull UUID mover, @NotNull UUID owner, long ticketId) {
        Optional<Place> from = this.target.placeOf(mover);
        if (this.target.isLocal(owner)) {
            return CompletableFuture.runAsync(() -> remember(mover, from), this.ioExecutor).thenApplyAsync(done -> {
                this.target.teleportToPlayer(mover, owner);
                return (MoveResult) new MoveResult.Teleported();
            }, this.mainThread);
        }
        return CompletableFuture.supplyAsync(() -> prepareTransfer(mover, owner, ticketId, from), this.ioExecutor)
                .thenApplyAsync(prepared -> {
                    prepared.address().ifPresent(address -> {
                        if (this.target.isLocal(mover)) {
                            this.target.transfer(mover, address.host(), address.port());
                        } else {
                            // They left while this was being prepared. Their destination must not wait
                            // for them: it would move them on their next join, wherever that was.
                            this.ioExecutor.execute(() -> this.arrivals.take(mover));
                        }
                    });
                    return prepared.result();
                }, this.mainThread);
    }

    private @NotNull Prepared prepareTransfer(@NotNull UUID mover, @NotNull UUID owner, long ticketId,
                                              @NotNull Optional<Place> from) {
        if (!this.presence.healthy()) {
            return new Prepared(new MoveResult.Unavailable(), Optional.empty());
        }
        Optional<PresenceEntry> where = this.presence.of(owner);
        if (where.isEmpty()) {
            // Just after Redis comes back, an owner who cannot be found may simply not be reported yet.
            return new Prepared(this.presence.settled() ? new MoveResult.OwnerOffline()
                    : new MoveResult.Unavailable(), Optional.empty());
        }
        String server = where.get().server();
        ServerAddress address = this.network.servers().get(server);
        if (address == null) {
            return new Prepared(new MoveResult.UnknownServer(server), Optional.empty());
        }
        // First, and only then anything else: without it they would arrive at the other server's spawn.
        if (!this.arrivals.put(mover, new Arrival.ToPlayer(ticketId, owner))) {
            return new Prepared(new MoveResult.Unavailable(), Optional.empty());
        }
        remember(mover, from);
        return new Prepared(new MoveResult.Transferring(server), Optional.of(address));
    }

    private void remember(@NotNull UUID mover, @NotNull Optional<Place> from) {
        from.ifPresent(place -> this.returnPoints.saveIfAbsent(mover, place, this.clock.instant()));
    }

    /** @param address where to send the player; empty when they are not being sent anywhere */
    private record Prepared(@NotNull MoveResult result, @NotNull Optional<ServerAddress> address) {
    }
}
