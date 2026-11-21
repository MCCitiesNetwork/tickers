package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import org.jetbrains.annotations.NotNull;

/** What happened when staff tried to reject a waiting ticket. */
public sealed interface RejectResult {

    /** @param credits the staff member who rejected it and what they earned; none for the console */
    record Rejected(@NotNull Ticket ticket, @NotNull Credits credits) implements RejectResult {
    }

    record NotWaiting(@NotNull TicketStage stage) implements RejectResult {
    }
}
