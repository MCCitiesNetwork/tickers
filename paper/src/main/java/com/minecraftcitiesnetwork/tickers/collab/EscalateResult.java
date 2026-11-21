package com.minecraftcitiesnetwork.tickers.collab;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.ticket.TransferResult;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** What happened when a lead escalated their ticket to a chosen staff member. */
public sealed interface EscalateResult {

    record Escalated(@NotNull Ticket ticket, @NotNull UUID to, @NotNull Tier tier) implements EscalateResult {
    }

    /** The chosen staff member is no longer free, or is not of the next tier. */
    record NotAvailable() implements EscalateResult {
    }

    /** The handover itself was refused, for the same reasons a transfer can be. */
    record Refused(@NotNull TransferResult reason) implements EscalateResult {
    }
}
