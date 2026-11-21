package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A waiting ticket was rejected by staff, with a reason. */
public final class TicketRejectedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String reason;

    public TicketRejectedEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
                               @NotNull String reason) {
        super(ticket, actor, localOrigin);
        this.reason = reason;
    }

    /** The reason given, as plain text a player typed or chose. Never parse it as MiniMessage. */
    public @NotNull String reason() {
        return this.reason;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
