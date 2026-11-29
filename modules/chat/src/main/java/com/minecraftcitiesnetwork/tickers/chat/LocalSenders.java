package com.minecraftcitiesnetwork.tickers.chat;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Who is on this server, for threads that may not ask the server. CarbonChat handles a message on
 * the chat thread, or on its messaging thread for one relayed from another server, and the
 * server's own list of players may only be read from the main thread.
 *
 * <p>It answers where a player is now, not where a message was sent from, which CarbonChat does
 * not tell a plugin. So a message is saved twice only if its sender changes server and joins the
 * next one before the message has been relayed there, and lost only if they quit while it is
 * still being handled.
 */
public final class LocalSenders implements Listener {

    private final Set<UUID> here = ConcurrentHashMap.newKeySet();

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        joined(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        left(event.getPlayer().getUniqueId());
    }

    // Plain UUIDs in, so a test needs no event and no Player.
    void joined(@NotNull UUID player) {
        this.here.add(player);
    }

    void left(@NotNull UUID player) {
        this.here.remove(player);
    }

    /** Safe from any thread. */
    public boolean isHere(@NotNull UUID player) {
        return this.here.contains(player);
    }
}
