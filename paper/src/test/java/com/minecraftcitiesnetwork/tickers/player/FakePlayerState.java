package com.minecraftcitiesnetwork.tickers.player;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** A player's state held in memory, for tests. */
public final class FakePlayerState implements PlayerState {

    public final List<Component> received = new ArrayList<>();
    private boolean invulnerable;
    private boolean allowFlight;
    private boolean flying;

    @Override
    public boolean isInvulnerable() {
        return this.invulnerable;
    }

    @Override
    public void setInvulnerable(boolean value) {
        this.invulnerable = value;
    }

    @Override
    public boolean allowFlight() {
        return this.allowFlight;
    }

    @Override
    public void setAllowFlight(boolean value) {
        this.allowFlight = value;
    }

    public boolean isFlying() {
        return this.flying;
    }

    @Override
    public void setFlying(boolean value) {
        this.flying = value;
    }

    @Override
    public void send(@NotNull Component message) {
        this.received.add(message);
    }
}
