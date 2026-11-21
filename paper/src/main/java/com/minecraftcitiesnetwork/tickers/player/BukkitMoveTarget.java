package com.minecraftcitiesnetwork.tickers.player;

import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** Moves real players: teleports on this server, transfer packets to another. Main thread only. */
public final class BukkitMoveTarget implements MoveTarget {

    private final Server server;
    private final String serverId;

    public BukkitMoveTarget(@NotNull Server server, @NotNull String serverId) {
        this.server = server;
        this.serverId = serverId;
    }

    @Override
    public boolean isLocal(@NotNull UUID player) {
        return this.server.getPlayer(player) != null;
    }

    @Override
    public @NotNull Optional<Place> placeOf(@NotNull UUID player) {
        return Optional.ofNullable(this.server.getPlayer(player)).map(Player::getLocation)
                .map(location -> new Place(this.serverId, location.getWorld().getName(), location.getX(),
                        location.getY(), location.getZ(), location.getYaw(), location.getPitch()));
    }

    @Override
    public void teleportToPlayer(@NotNull UUID mover, @NotNull UUID target) {
        Player moving = this.server.getPlayer(mover);
        Player destination = this.server.getPlayer(target);
        if (moving != null && destination != null) {
            moving.teleportAsync(destination.getLocation());
        }
    }

    @Override
    public boolean teleportToPlace(@NotNull UUID mover, @NotNull Place place) {
        Player moving = this.server.getPlayer(mover);
        World world = this.server.getWorld(place.world());
        if (moving == null || world == null) {
            return false;
        }
        moving.teleportAsync(new Location(world, place.x(), place.y(), place.z(), place.yaw(), place.pitch()));
        return true;
    }

    @Override
    public void transfer(@NotNull UUID mover, @NotNull String host, int port) {
        Player moving = this.server.getPlayer(mover);
        if (moving != null) {
            moving.transfer(host, port);
        }
    }
}
