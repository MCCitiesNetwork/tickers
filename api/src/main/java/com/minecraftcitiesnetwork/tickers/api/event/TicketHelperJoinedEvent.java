package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A staff member joined a ticket as a helper. */
public final class TicketHelperJoinedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID helper;

    public TicketHelperJoinedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            @NotNull UUID helper) {
        super(ticket, actor, localOrigin);
        this.helper = helper;
    }

    /** Who joined. */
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
