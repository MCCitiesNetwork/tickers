package com.minecraftcitiesnetwork.tickers.stats;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** One page of finished tickets, newest first. Pages are 1-based, and there is always at least one. */
public record HistoryPage(@NotNull List<HistoryEntry> entries, int page, int pages) {

    public HistoryPage {
        entries = List.copyOf(entries);
    }
}
