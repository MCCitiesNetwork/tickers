package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A ticket was closed. */
public final class TicketClosedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final List<UUID> credited;

    public TicketClosedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
                             @NotNull List<UUID> credited) {
        super(ticket, actor, localOrigin);
        this.credited = List.copyOf(credited);
    }

    /** The staff credited with resolving the ticket: its lead, and whoever else the credit mode names. */
    public @NotNull List<UUID> credited() {
        return this.credited;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
