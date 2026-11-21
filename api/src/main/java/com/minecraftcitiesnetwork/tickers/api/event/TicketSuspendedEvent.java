package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A waiting ticket was suspended: it keeps its place, but nobody can claim it. */
public final class TicketSuspendedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    public TicketSuspendedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin) {
        super(ticket, actor, localOrigin);
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
