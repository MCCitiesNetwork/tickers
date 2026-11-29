package com.minecraftcitiesnetwork.tickers.player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** A player's state held in memory, for tests. */
public final class FakePlayerState implements PlayerState {

    public final List<Component> received = new ArrayList<>();
    private boolean invulnerable;
    private boolean allowFlight;
    private boolean flying;
    private final Set<EffectMark> marks = EnumSet.noneOf(EffectMark.class);
    /** False once this visit has ended: the player left, whether or not they have come back since. */
    public boolean connected = true;
    /** Runs as a message is sent, for a test to make sending fail. */
    public Runnable onSend = () -> { };
    /** Runs as invulnerability is set, for a test to make that fail. */
    public Runnable onSetInvulnerable = () -> { };

    @Override
    public boolean isConnected() {
        return this.connected;
    }

    @Override
    public boolean isInvulnerable() {
        return this.invulnerable;
    }

    @Override
    public void setInvulnerable(boolean value) {
        this.onSetInvulnerable.run();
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
    public boolean isMarked(@NotNull EffectMark mark) {
        return this.marks.contains(mark);
    }

    @Override
    public void mark(@NotNull EffectMark mark, boolean on) {
        if (on) {
            this.marks.add(mark);
        } else {
            this.marks.remove(mark);
        }
    }

    /** The player's next visit, as the game would load them: what was saved comes back, flight does not. */
    public @NotNull FakePlayerState nextVisit() {
        FakePlayerState next = new FakePlayerState();
        next.invulnerable = this.invulnerable;
        next.marks.addAll(this.marks);
        return next;
    }

    @Override
    public void send(@NotNull Component message) {
        this.onSend.run();
        this.received.add(message);
    }
}
