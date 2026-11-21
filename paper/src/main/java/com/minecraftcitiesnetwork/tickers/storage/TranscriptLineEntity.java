package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A TranscriptLine row: one ticket chat message, as plain text. */
record TranscriptLineEntity(long id, long ticketId, @NotNull UUID senderUuid, @NotNull String message,
                            @NotNull Instant sentTime) {
}
