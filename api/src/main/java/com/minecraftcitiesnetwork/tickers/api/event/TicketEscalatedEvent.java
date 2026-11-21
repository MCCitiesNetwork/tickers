package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A ticket was handed up to a staff member of the next tier. */
public final class TicketEscalatedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID from;
    private final UUID to;
    private final String tier;

    public TicketEscalatedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            @NotNull UUID from, @NotNull UUID to, @NotNull String tier) {
        super(ticket, actor, localOrigin);
        this.from = from;
        this.to = to;
        this.tier = tier;
    }

    /** Who was leading it. */
    public @NotNull UUID from() {
        return this.from;
    }

    /** Who leads it now. */
    public @NotNull UUID to() {
        return this.to;
    }

    /** The id of the tier it went up to. */
    public @NotNull String tier() {
        return this.tier;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
