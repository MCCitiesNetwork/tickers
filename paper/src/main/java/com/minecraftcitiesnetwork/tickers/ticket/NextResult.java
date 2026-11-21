package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import org.jetbrains.annotations.NotNull;

/** What happened when a staff member asked for the next ticket. */
public sealed interface NextResult {

    record Claimed(@NotNull Ticket ticket) implements NextResult {
    }

    record NoneWaiting() implements NextResult {
    }

    /** Tickets are waiting, but none this staff member could take has its owner online. */
    record NoneOnline() implements NextResult {
    }

    /** The staff member may not claim anything right now. */
    record Refused(@NotNull ClaimResult reason) implements NextResult {
    }
}
