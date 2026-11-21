package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.network.Arrival;
import com.minecraftcitiesnetwork.tickers.network.Arrivals;
import java.util.UUID;
import java.util.concurrent.Executor;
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
    private final Executor ioExecutor;
    private final Executor afterSpawn;

    /** @param afterSpawn runs on the main thread a tick later, once the joining player is fully in the world */
    public ArrivalListener(@NotNull Arrivals arrivals, @NotNull MoveTarget target, @NotNull Executor ioExecutor,
                           @NotNull Executor afterSpawn) {
        this.arrivals = arrivals;
        this.target = target;
        this.ioExecutor = ioExecutor;
        this.afterSpawn = afterSpawn;
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        arrived(event.getPlayer().getUniqueId());
    }

    // A plain UUID in, so a test needs no event and no Player.
    void arrived(@NotNull UUID player) {
        this.ioExecutor.execute(() -> this.arrivals.take(player).ifPresent(arrival ->
                this.afterSpawn.execute(() -> {
                    switch (arrival) {
                        case Arrival.ToPlayer toPlayer -> {
                            // The owner may have left this server while the staff member was on their way.
                            if (this.target.isLocal(toPlayer.target())) {
                                this.target.teleportToPlayer(player, toPlayer.target());
                            }
                        }
                        case Arrival.ToPlace toPlace -> this.target.teleportToPlace(player, toPlace.place());
                    }
                })));
    }
}
