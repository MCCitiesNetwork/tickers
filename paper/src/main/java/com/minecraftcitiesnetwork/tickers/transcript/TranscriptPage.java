package com.minecraftcitiesnetwork.tickers.transcript;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** One page of a ticket's chat, oldest first. A ticket with no chat has one empty page. */
public record TranscriptPage(long ticketId, @NotNull List<TranscriptLine> lines, int page, int pages) {

    public TranscriptPage {
        lines = List.copyOf(lines);
    }
}
