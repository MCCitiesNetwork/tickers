package com.minecraftcitiesnetwork.tickers.api.event;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A staff member earned shop points for finishing a ticket. Fired once per staff member who earned them. */
public final class PointsEarnedEvent extends TicketEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID staff;
    private final long points;
    private final long balance;

    public PointsEarnedEvent(@NotNull Ticket ticket, boolean localOrigin, @NotNull UUID staff, long points,
                             long balance) {
        super(ticket, Optional.of(staff), localOrigin);
        this.staff = staff;
        this.points = points;
        this.balance = balance;
    }

    public @NotNull UUID staff() {
        return this.staff;
    }

    /** How many points they earned for this ticket. */
    public long points() {
        return this.points;
    }

    /** Their balance just after earning them. */
    public long balance() {
        return this.balance;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
