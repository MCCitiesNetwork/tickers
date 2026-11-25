package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import java.util.UUID;
import java.util.concurrent.Executor;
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
    private final LoggedTasks tasks;
    private final Executor afterSpawn;

    /** @param afterSpawn runs on the main thread a tick later, once the joining player is fully in the world */
    public ArrivalListener(@NotNull Arrivals arrivals, @NotNull MoveTarget target, @NotNull String serverId,
                           @NotNull Executor ioExecutor, @NotNull Executor afterSpawn, @NotNull Logger logger) {
        this.serverId = serverId;
        this.arrivals = arrivals;
        this.target = target;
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
                .thenAccept(arrival -> arrival.ifPresent(found -> handOver(player, found)));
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
                if (toPlace.place().server().equals(this.serverId)) {
                    this.target.teleportToPlace(player, toPlace.place());
                }
            }
        }
    }
}
