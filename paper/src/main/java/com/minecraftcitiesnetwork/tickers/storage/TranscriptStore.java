package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.transcript.TranscriptLine;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Saved ticket chat. Every method blocks. */
public final class TranscriptStore {

    private final MariaDatabase database;

    public TranscriptStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    public void add(long ticketId, @NotNull UUID sender, @NotNull String message, @NotNull Instant sentTime) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            session.transcriptLineMapper().insert(ticketId, sender, message, sentTime.truncatedTo(ChronoUnit.SECONDS));
        }
    }

    public @NotNull List<TranscriptLine> page(long ticketId, int offset, int limit) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.transcriptLineMapper().selectPage(ticketId, offset, limit).stream()
                    .map(row -> new TranscriptLine(row.senderUuid(), row.message(), row.sentTime())).toList();
        }
    }

    public int count(long ticketId) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.transcriptLineMapper().countOf(ticketId);
        }
    }
}
