package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A TicketHold row. lastNoticeTime is null until the first reminder has been sent. */
record TicketHoldEntity(long ticketId, @NotNull String party, @NotNull Instant startedTime,
                        @NotNull Instant deadline, @Nullable Instant lastNoticeTime) {
}
