package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;

/**
 * Invulnerability and flight for staff handling a ticket. It remembers what it switched on and
 * undoes only that: flight or invulnerability a player has from anywhere else is left alone.
 *
 * <p>The memory is per server and lost on restart. When a player joins while still handling a
 * ticket, the effects are simply applied again. Main thread only.
 */
public final class StaffEffects {

    private final AtomicReference<TicketSettings> settings;
    private final MessageContainer messages;
    private final Set<UUID> madeInvulnerable = new HashSet<>();
    private final Set<UUID> grantedFlight = new HashSet<>();

    public StaffEffects(@NotNull AtomicReference<TicketSettings> settings, @NotNull MessageContainer messages) {
        this.settings = settings;
        this.messages = messages;
    }

    /** Called when a staff member starts handling a ticket, and again when they join while handling one. */
    public void startHandling(@NotNull UUID staff, @NotNull PlayerState player) {
        if (!this.settings.get().invulnerability() || player.isInvulnerable()) {
            return;
        }
        player.setInvulnerable(true);
        this.madeInvulnerable.add(staff);
        player.send(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_ON));
    }

    /** Called when a staff member stops handling a ticket, for any reason. */
    public void stopHandling(@NotNull UUID staff, @NotNull PlayerState player) {
        if (this.madeInvulnerable.remove(staff)) {
            player.setInvulnerable(false);
            player.send(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_OFF));
        }
        if (this.grantedFlight.remove(staff)) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
    }

    /** Turns flight on, or off again if this granted it. Flight from elsewhere is never turned off. */
    public void toggleFlight(@NotNull UUID staff, @NotNull PlayerState player) {
        if (this.grantedFlight.remove(staff)) {
            player.setFlying(false);
            player.setAllowFlight(false);
            player.send(this.messages.messageFor(MessageKeys.EFFECTS_FLY_OFF));
            return;
        }
        if (!player.allowFlight()) {
            player.setAllowFlight(true);
            this.grantedFlight.add(staff);
        }
        player.setFlying(true);
        player.send(this.messages.messageFor(MessageKeys.EFFECTS_FLY_ON));
    }

    /** Drops what is remembered about a player who left this server. */
    public void forget(@NotNull UUID staff) {
        this.madeInvulnerable.remove(staff);
        this.grantedFlight.remove(staff);
    }
}
