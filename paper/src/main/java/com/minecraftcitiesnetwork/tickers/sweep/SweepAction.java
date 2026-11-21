package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/** One thing the sweeper should try. Each is a conditional change, so trying it on every server is safe. */
public sealed interface SweepAction {

    /** Put the ticket on hold: its owner or lead has been away longer than the debounce. */
    record Hold(long ticketId, @NotNull HoldParty party, @NotNull Instant deadline) implements SweepAction {
    }

    /** Take the ticket off hold: the absent party is back. */
    record Resume(long ticketId) implements SweepAction {
    }

    /** Return the ticket to the queue: the grace period ran out. */
    record Requeue(long ticketId) implements SweepAction {
    }

    /** Tell the party who is waiting how long is left. */
    record HoldNotice(long ticketId) implements SweepAction {
    }
}
