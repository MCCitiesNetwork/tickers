package com.minecraftcitiesnetwork.tickers.api;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Saves ticket chat with its ticket. */
public interface TranscriptWriter {

    /**
     * Saves one message. Returns at once; the write happens in the background, and a failure is
     * logged. Call it on exactly one server per message, or the message is saved twice.
     *
     * @param plainText the message as plain text. It is never parsed as MiniMessage when shown.
     */
    void write(long ticketId, @NotNull UUID sender, @NotNull String plainText, @NotNull Instant sentTime);
}
