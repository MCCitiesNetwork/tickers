package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A helper stopped helping on a ticket that is still being handled. */
public final class TicketHelperLeftEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID helper;

    public TicketHelperLeftEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            @NotNull UUID helper) {
        super(ticket, actor, localOrigin);
        this.helper = helper;
    }

    /** Who left. */
    public @NotNull UUID helper() {
        return this.helper;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
