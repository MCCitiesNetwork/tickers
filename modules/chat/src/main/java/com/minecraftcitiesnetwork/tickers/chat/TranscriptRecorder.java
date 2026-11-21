package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TranscriptWriter;
import java.time.Clock;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Saves ticket chat with its ticket. A message crosses to every server, but the chat plugin
 * raises its chat event only where the sender is, so saving there saves it exactly once.
 */
public final class TranscriptRecorder {

    private final MembershipCache cache;
    private final TranscriptWriter writer;
    private final Clock clock;

    public TranscriptRecorder(@NotNull MembershipCache cache, @NotNull TranscriptWriter writer, @NotNull Clock clock) {
        this.cache = cache;
        this.writer = writer;
        this.clock = clock;
    }

    /**
     * @param senderIsHere whether the sender is on this server
     * @param plainText    the message as plain text
     * @return whether it was saved
     */
    public boolean record(@NotNull UUID sender, boolean senderIsHere, @NotNull String channel,
                          @NotNull String plainText) {
        if (!senderIsHere || !ChatPort.TICKET_CHANNEL.equals(channel) || plainText.isBlank()) {
            return false;
        }
        return this.cache.ticketOf(sender).map(ticketId -> {
            this.writer.write(ticketId, sender, plainText, this.clock.instant());
            return true;
        }).orElse(false);
    }
}
