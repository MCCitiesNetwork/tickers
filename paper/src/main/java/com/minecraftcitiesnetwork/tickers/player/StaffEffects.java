package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import java.util.Collection;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Invulnerability and flight for staff handling a ticket. It undoes only what it switched on:
 * flight or invulnerability a player has from anywhere else is left alone.
 *
 * <p>What it switched on is noted on the player ({@link EffectMark}), not in memory. The game
 * saves invulnerability with a player, so it outlasts a visit, and a server that stops without
 * warning never gets to undo it. The note is saved with it, so whenever the effect is still on,
 * so is the knowledge of whose it is. Main thread only.
 */
public final class StaffEffects {

    private final AtomicReference<TicketSettings> settings;
    private final MessageContainer messages;

    public StaffEffects(@NotNull AtomicReference<TicketSettings> settings, @NotNull MessageContainer messages) {
        this.settings = settings;
        this.messages = messages;
    }

    /**
     * Called when a ticket becomes a staff member's to handle: they claim it, are handed it or
     * join it as a helper. They are told. Nothing is done to a player who has left.
     */
    public void startHandling(@NotNull PlayerState player) {
        if (giveInvulnerability(player)) {
            player.send(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_ON));
        }
    }

    /** Called when a staff member stops handling a ticket, for any reason. */
    public void stopHandling(@NotNull PlayerState player) {
        if (!player.isConnected()) {
            // A dead player object. What it had on was undone as they left.
            return;
        }
        if (endInvulnerability(player)) {
            player.send(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_OFF));
        }
        endFlight(player);
    }

    /**
     * Called as a player leaves, and for everyone online as the plugin is disabled: both come
     * before the game saves them. Their effects are undone, so that nothing is saved switched on:
     * the ticket may be finished by the time they come back. If it is still theirs,
     * {@link #joined} gives them back. Needs nothing but the player, so it works during shutdown.
     */
    public void leaving(@NotNull PlayerState player) {
        endInvulnerability(player);
        endFlight(player);
    }

    /**
     * {@link #leaving} for everyone online, as the plugin is disabled. One player whose effects
     * cannot be undone does not keep the others': theirs are undone when they next join.
     */
    public void leavingAll(@NotNull Collection<? extends PlayerState> players, @NotNull Logger logger) {
        for (PlayerState player : players) {
            try {
                leaving(player);
            } catch (RuntimeException thrown) {
                logger.log(Level.SEVERE, "Could not undo a player's staff effects as the plugin was disabled.",
                        thrown);
            }
        }
    }

    /**
     * Called when a player has joined, with whether they are handling a ticket. When that could
     * not be read, they count as handling nothing ({@link EventEffects#joined}). Anything still noted
     * on them is from a visit the server never saw end. Flight is taken away, since it is only
     * ever given on request. Invulnerability is kept while they handle a ticket
     * and taken away otherwise.
     *
     * <p>Someone handling a ticket gets back the invulnerability that {@link #leaving} undid, and
     * is not told: they were told when the ticket became theirs, and changing server or joining
     * again mid-ticket changes nothing for them.
     */
    public void joined(@NotNull PlayerState player, boolean handling) {
        if (!player.isConnected()) {
            return;
        }
        endFlight(player);
        if (handling) {
            giveInvulnerability(player);
        } else {
            endInvulnerability(player);
        }
    }

    /** Turns flight on, or off again if this granted it. Flight from elsewhere is never turned off. */
    public void toggleFlight(@NotNull PlayerState player) {
        if (!player.isConnected()) {
            return;
        }
        if (endFlight(player)) {
            player.send(this.messages.messageFor(MessageKeys.EFFECTS_FLY_OFF));
            return;
        }
        if (!player.allowFlight()) {
            player.setAllowFlight(true);
            player.mark(EffectMark.FLIGHT, true);
        }
        player.setFlying(true);
        player.send(this.messages.messageFor(MessageKeys.EFFECTS_FLY_ON));
    }

    /** @return whether it was given: not to a player who has left, or who is invulnerable already */
    private boolean giveInvulnerability(@NotNull PlayerState player) {
        // Often called after a lookup, by which time the player may have left. Already invulnerable,
        // it is either this plugin's from before, and noted, or someone else's, and not to be noted.
        if (!player.isConnected() || !this.settings.get().invulnerability() || player.isInvulnerable()) {
            return false;
        }
        player.setInvulnerable(true);
        player.mark(EffectMark.INVULNERABLE, true);
        return true;
    }

    /** @return whether there was any of this plugin's to end */
    private static boolean endInvulnerability(@NotNull PlayerState player) {
        if (!player.isMarked(EffectMark.INVULNERABLE)) {
            return false;
        }
        player.mark(EffectMark.INVULNERABLE, false);
        player.setInvulnerable(false);
        return true;
    }

    /** @return whether there was any of this plugin's to end */
    private static boolean endFlight(@NotNull PlayerState player) {
        if (!player.isMarked(EffectMark.FLIGHT)) {
            return false;
        }
        player.mark(EffectMark.FLIGHT, false);
        player.setFlying(false);
        player.setAllowFlight(false);
        return true;
    }
}
