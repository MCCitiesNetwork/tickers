package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TranscriptLine table: ticket chat, saved with its ticket. */
public interface TranscriptLineMapper {

    void insert(long ticketId, @NotNull UUID senderUuid, @NotNull String message, @NotNull Instant sentTime);

    /** One slice of a ticket's chat, in the order it was written. */
    @NotNull List<TranscriptLineEntity> selectPage(long ticketId, int offset, int limit);

    int countOf(long ticketId);
}
