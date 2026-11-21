package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.Event;
import org.jetbrains.annotations.NotNull;

/**
 * Something that happened to a ticket. Fired on the main thread of every server on the network,
 * not only the one where it happened: check {@link #isLocalOrigin()} to act exactly once.
 */
public abstract class TicketEvent extends Event {

    private final Ticket ticket;
    private final Optional<UUID> actor;
    private final boolean localOrigin;

    protected TicketEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin) {
        super(false);
        this.ticket = ticket;
        this.actor = actor;
        this.localOrigin = localOrigin;
    }

    /** The ticket as it was just after the event. */
    public @NotNull Ticket ticket() {
        return this.ticket;
    }

    /** The player who caused the event; empty for the console or the system. */
    public @NotNull Optional<UUID> actor() {
        return this.actor;
    }

    /** Whether the event happened on this server. Exactly one server sees {@code true}. */
    public boolean isLocalOrigin() {
        return this.localOrigin;
    }
}
