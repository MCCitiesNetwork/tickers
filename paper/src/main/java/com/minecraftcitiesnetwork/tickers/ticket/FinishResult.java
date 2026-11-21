package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import org.jetbrains.annotations.NotNull;

/** What happened when a lead tried to drop or close the ticket they are handling. */
public sealed interface FinishResult {

    /** @param credits who was credited and what they earned; none for a dropped ticket */
    record Finished(@NotNull Ticket ticket, @NotNull Credits credits) implements FinishResult {
    }

    /** The staff member is not leading a ticket. */
    record NotLeading() implements FinishResult {
    }

    /** The ticket moved on before this call, for example it was removed. */
    record NotInExpectedStage(@NotNull TicketStage stage) implements FinishResult {
    }
}
