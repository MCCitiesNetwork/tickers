package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Finishes a move that began on another server: when a player joins with a destination waiting
 * for them, they are taken to it.
 */
public final class ArrivalListener implements Listener {

    private final Arrivals arrivals;
    private final MoveTarget target;
    private final String serverId;
    private final BiFunction<UUID, Long, CompletableFuture<Boolean>> stillTheirs;
    private final BiConsumer<UUID, Place> forgetReturnPoint;
    private final LoggedTasks tasks;
    private final Executor afterSpawn;

    /**
     * @param stillTheirs       whether a staff member is still handling a ticket
     * @param forgetReturnPoint blocking: forgets the place a staff member was at before their ticket, if
     *                          it is still the one saved
     * @param afterSpawn        runs on the main thread a tick later, once the joining player is fully in the world
     */
    public ArrivalListener(@NotNull Arrivals arrivals, @NotNull MoveTarget target, @NotNull String serverId,
                           @NotNull BiFunction<UUID, Long, CompletableFuture<Boolean>> stillTheirs,
                           @NotNull BiConsumer<UUID, Place> forgetReturnPoint,
                           @NotNull Executor ioExecutor, @NotNull Executor afterSpawn, @NotNull Logger logger) {
        this.stillTheirs = stillTheirs;
        this.forgetReturnPoint = forgetReturnPoint;
        this.arrivals = arrivals;
        this.target = target;
        this.serverId = serverId;
        this.tasks = new LoggedTasks(ioExecutor, logger);
        this.afterSpawn = afterSpawn;
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        arrived(event.getPlayer().getUniqueId());
    }

    // A plain UUID in, so a test needs no event and no Player.
    void arrived(@NotNull UUID player) {
        // A failed lookup is logged by the task itself.
        this.tasks.supply("look up where an arriving player was being sent", () -> this.arrivals.take(player))
                .thenAccept(arrival -> arrival.ifPresent(found -> stillWanted(player, found)
                        .thenAccept(wanted -> {
                            if (wanted) {
                                handOver(player, found);
                            }
                        })));
    }

    /** Whether the destination still stands: one for a ticket does only while the ticket is theirs. */
    private @NotNull CompletableFuture<Boolean> stillWanted(@NotNull UUID player, @NotNull Arrival arrival) {
        if (!(arrival instanceof Arrival.ToPlayer toPlayer)) {
            return CompletableFuture.completedFuture(true);
        }
        // The destination has been read, and so removed. If the database cannot say whether the
        // ticket is still theirs, they are taken to it: the other way they would be left at spawn
        // with a ticket to handle. The failed read is logged where it happens.
        return this.stillTheirs.apply(player, toPlayer.ticketId()).exceptionally(unknown -> true);
    }

    private void handOver(@NotNull UUID player, @NotNull Arrival arrival) {
        this.tasks.guard("take an arriving player to where they were sent",
                () -> this.afterSpawn.execute(() -> deliver(player, arrival)));
    }

    private void deliver(@NotNull UUID player, @NotNull Arrival arrival) {
        switch (arrival) {
            case Arrival.ToPlayer toPlayer -> {
                // The owner may have left this server while the staff member was on their way.
                if (this.target.isLocal(toPlayer.target())) {
                    this.target.teleportToPlayer(player, toPlayer.target());
                }
            }
            case Arrival.ToPlace toPlace -> {
                // A place is on one server. Left over from a move they did not finish, it may name
                // a world this server has too.
                // If they have left again in the tick since they joined, they have not used it.
                if (toPlace.place().server().equals(this.serverId) && this.target.isLocal(player)) {
                    this.target.teleportToPlace(player, toPlace.place());
                    // Forgotten here, on arrival, not when they were sent: a client that never
                    // connects must not cost them their way back. A place whose world has gone
                    // is forgotten too, since it cannot be offered again.
                    this.tasks.run("forget a used return point",
                            () -> this.forgetReturnPoint.accept(player, toPlace.place()));
                }
            }
        }
    }
}
