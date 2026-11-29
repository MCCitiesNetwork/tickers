package com.minecraftcitiesnetwork.tickers.player;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The few things staff effects do to a player, so the rules can be tested without one. */
public interface PlayerState {

    /**
     * Whether this is still the player's current visit. False once they have left, even if they
     * have joined again since: that is a new player object, and this one does nothing any more.
     */
    boolean isConnected();

    boolean isInvulnerable();

    void setInvulnerable(boolean value);

    boolean allowFlight();

    void setAllowFlight(boolean value);

    void setFlying(boolean value);

    /** Whether the mark is on this player. It is saved with them, so it outlasts a visit and a restart. */
    boolean isMarked(@NotNull EffectMark mark);

    void mark(@NotNull EffectMark mark, boolean on);

    void send(@NotNull Component message);
}
