package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A ticket on hold went back into the queue, at its original place, and its handlers were released. */
public final class TicketRequeuedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final int position;

    public TicketRequeuedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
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
