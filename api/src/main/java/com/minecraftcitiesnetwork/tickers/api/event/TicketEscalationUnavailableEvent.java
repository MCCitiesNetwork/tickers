package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A lead asked to escalate their ticket, and nobody of the next tier was free to take it. */
public final class TicketEscalationUnavailableEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String tier;

    public TicketEscalationUnavailableEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            @NotNull String tier) {
        super(ticket, actor, localOrigin);
        this.tier = tier;
    }

    /** The id of the tier that was asked for. */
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
