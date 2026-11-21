package com.minecraftcitiesnetwork.tickers.chat;

import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** What the module asks of the chat plugin, with none of its types, so the rules test without it. Main thread only. */
public interface ChatPort {

    /** The key of the ticket chat channel. */
    String TICKET_CHANNEL = "tickers:ticket";

    boolean isOnlineHere(@NotNull UUID player);

    /** The key of the channel the player talks in; empty when they are in the default channel, or not here. */
    @NotNull Optional<String> currentChannel(@NotNull UUID player);

    /** Moves a player on this server into a channel. An unknown channel moves them to the default one. */
    void switchTo(@NotNull UUID player, @NotNull Optional<String> channel);

    /** Sends a line to a player on this server. Does nothing if they are not here. */
    void tell(@NotNull UUID player, @NotNull Component message);

    /** The player's name as chat shows it; their UUID's start if they are not here. */
    @NotNull String nameOf(@NotNull UUID player);
}
