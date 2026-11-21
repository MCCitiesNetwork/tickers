package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A ticket being handled was put on hold because its owner or its lead left the network. */
public final class TicketHeldEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final boolean leadAway;
    private final Instant deadline;

    public TicketHeldEvent(@NotNull Ticket ticket, @NotNull Optional<UUID> actor, boolean localOrigin,
            boolean leadAway, @NotNull Instant deadline) {
        super(ticket, actor, localOrigin);
        this.leadAway = leadAway;
        this.deadline = deadline;
    }

    /** Whether it is the lead who is away; otherwise it is the owner. */
    public boolean leadAway() {
        return this.leadAway;
    }

    /** When the ticket returns to the queue unless they come back. */
    public @NotNull Instant deadline() {
        return this.deadline;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
