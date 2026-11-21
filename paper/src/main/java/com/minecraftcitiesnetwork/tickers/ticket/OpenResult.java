package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** What happened when a player tried to open a ticket. */
public sealed interface OpenResult {

    /** @param position the ticket's 1-based place in the queue */
    record Opened(@NotNull Ticket ticket, int position) implements OpenResult {
    }

    /**
     * The type's limit is already held by an open ticket.
     *
     * @param messageKey the type's own wording for this
     * @param existing   the ticket holding the limit; empty if it finished in the meantime
     */
    record AlreadyOpen(@NotNull String messageKey, @NotNull Optional<Ticket> existing) implements OpenResult {
    }

    record OnCooldown(long secondsLeft) implements OpenResult {
    }

    /** Tickets are blocked while no on-duty staff are online, and none are. */
    record NoStaff() implements OpenResult {
    }
}
