package com.minecraftcitiesnetwork.tickers.ticket;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** One page of the queue. Pages are 1-based, and there is always at least one. */
public record QueuePage(@NotNull List<QueueEntry> entries, int page, int pages) {

    public QueuePage {
        entries = List.copyOf(entries);
    }
}
