package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import org.jetbrains.annotations.NotNull;

/** What happened when a player tried to cancel their ticket. */
public sealed interface CancelResult {

    record Cancelled(@NotNull Ticket ticket) implements CancelResult {
    }

    record NoTicket() implements CancelResult {
    }

    /** The ticket is past the point where its owner may cancel it. */
    record NotCancellable(@NotNull TicketStage stage) implements CancelResult {
    }
}
