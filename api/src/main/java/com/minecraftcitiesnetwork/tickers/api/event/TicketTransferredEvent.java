package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A ticket's lead handed it to another staff member. */
public final class TicketTransferredEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID from;
    private final UUID to;

    public TicketTransferredEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            @NotNull UUID from, @NotNull UUID to) {
        super(ticket, actor, localOrigin);
        this.from = from;
        this.to = to;
    }

    /** Who was leading it. */
    public @NotNull UUID from() {
        return this.from;
    }

    /** Who leads it now. */
    public @NotNull UUID to() {
        return this.to;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
