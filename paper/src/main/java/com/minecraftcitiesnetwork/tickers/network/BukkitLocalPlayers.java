package com.minecraftcitiesnetwork.tickers.network;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** The real players on this server. Main thread only. */
public final class BukkitLocalPlayers implements LocalPlayers {

    private final Server server;

    public BukkitLocalPlayers(@NotNull Server server) {
        this.server = server;
    }

    @Override
    public @NotNull Collection<UUID> online() {
        return this.server.getOnlinePlayers().stream().map(Player::getUniqueId).toList();
    }

    @Override
    public @NotNull Optional<Audience> audience(@NotNull UUID player) {
        return Optional.ofNullable(this.server.getPlayer(player));
    }

    @Override
    public boolean hasPermission(@NotNull UUID player, @NotNull String permission) {
        Player online = this.server.getPlayer(player);
        return online != null && online.hasPermission(permission);
    }

    @Override
    public void playSound(@NotNull UUID player, @NotNull String sound) {
        Player online = this.server.getPlayer(player);
        if (online == null || !Key.parseable(sound)) {
            return;
        }
        online.playSound(Sound.sound(Key.key(sound), Sound.Source.MASTER, 1.0f, 1.0f));
    }
}
