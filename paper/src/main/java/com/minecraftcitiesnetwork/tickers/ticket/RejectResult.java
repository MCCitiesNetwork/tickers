package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import org.jetbrains.annotations.NotNull;

/** What happened when staff tried to reject a waiting ticket. */
public sealed interface RejectResult {

    record Rejected(@NotNull Ticket ticket) implements RejectResult {
    }

    record NotWaiting(@NotNull TicketStage stage) implements RejectResult {
    }
}
