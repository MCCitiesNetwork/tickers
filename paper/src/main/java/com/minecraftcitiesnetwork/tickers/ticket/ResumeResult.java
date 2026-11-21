package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import org.jetbrains.annotations.NotNull;

/** What happened when someone tried to put their own suspended ticket back in the queue. */
public sealed interface ResumeResult {

    /** @param position the ticket's 1-based place in the queue */
    record Resumed(@NotNull Ticket ticket, int position) implements ResumeResult {
    }

    record NothingToResume() implements ResumeResult {
    }

    /**
     * They are still handling someone else's ticket. Their own stays suspended, or another staff
     * member could claim it while they are busy.
     */
    record StillHandling() implements ResumeResult {
    }
}
