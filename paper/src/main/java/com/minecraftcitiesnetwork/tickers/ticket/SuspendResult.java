package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import org.jetbrains.annotations.NotNull;

/** What happened when someone tried to suspend their own waiting ticket. */
public sealed interface SuspendResult {

    record Suspended(@NotNull Ticket ticket) implements SuspendResult {
    }

    /** They have no ticket waiting in the queue. */
    record NothingToSuspend() implements SuspendResult {
    }
}
