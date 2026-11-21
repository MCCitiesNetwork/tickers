package com.minecraftcitiesnetwork.tickers.stats;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketOutcome;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One finished ticket.
 *
 * @param finishedBy   who finished it; empty for the console or the system
 * @param handlers     every staff member who worked on it, in the order they joined
 * @param rejectReason present exactly when the ticket was rejected
 */
public record HistoryEntry(@NotNull Ticket ticket, @NotNull TicketOutcome outcome, @NotNull Instant finishedTime,
                           @NotNull Optional<UUID> finishedBy, @NotNull List<UUID> handlers,
                           @NotNull Optional<String> rejectReason) {

    public HistoryEntry {
        handlers = List.copyOf(handlers);
    }
}
