package com.minecraftcitiesnetwork.tickers.transcript;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** One saved ticket chat message. The text is plain: never parse it as MiniMessage. */
public record TranscriptLine(@NotNull UUID sender, @NotNull String message, @NotNull Instant sentTime) {
}
