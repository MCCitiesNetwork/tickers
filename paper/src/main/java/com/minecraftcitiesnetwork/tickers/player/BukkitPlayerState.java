package com.minecraftcitiesnetwork.tickers.player;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** A real player, for staff effects. A player who has gone offline simply ignores the calls. */
public record BukkitPlayerState(@NotNull Player player) implements PlayerState {

    @Override
    public boolean isConnected() {
        // Not isOnline(), which is true whenever any instance of this player is online.
        return this.player.isConnected();
    }

    @Override
    public boolean isInvulnerable() {
        return this.player.isInvulnerable();
    }

    @Override
    public void setInvulnerable(boolean value) {
        this.player.setInvulnerable(value);
    }

    @Override
    public boolean allowFlight() {
        return this.player.getAllowFlight();
    }

    @Override
    public void setAllowFlight(boolean value) {
        this.player.setAllowFlight(value);
    }

    @Override
    public void setFlying(boolean value) {
        // Bukkit refuses setFlying(true) for a player who may not fly.
        if (!value || this.player.getAllowFlight()) {
            this.player.setFlying(value);
        }
    }

    @Override
    public void send(@NotNull Component message) {
        this.player.sendMessage(message);
    }
}
