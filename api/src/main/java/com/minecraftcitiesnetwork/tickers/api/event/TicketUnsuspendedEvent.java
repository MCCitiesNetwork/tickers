package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A suspended ticket is waiting to be claimed again. */
public final class TicketUnsuspendedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final int position;

    public TicketUnsuspendedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            int position) {
        super(ticket, actor, localOrigin);
        this.position = position;
    }

    /** Its 1-based place in the queue. */
    public int position() {
        return this.position;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
