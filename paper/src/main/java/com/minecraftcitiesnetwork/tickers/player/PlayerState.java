package com.minecraftcitiesnetwork.tickers.player;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The few things staff effects do to a player, so the rules can be tested without one. */
public interface PlayerState {

    boolean isInvulnerable();

    void setInvulnerable(boolean value);

    boolean allowFlight();

    void setAllowFlight(boolean value);

    void setFlying(boolean value);

    void send(@NotNull Component message);
}
