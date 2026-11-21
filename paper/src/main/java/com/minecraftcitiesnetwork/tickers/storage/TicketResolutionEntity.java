package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A TicketResolution row. finishedByUuid is null for the console or the system. */
record TicketResolutionEntity(long ticketId, @NotNull String outcome, @NotNull Instant finishedTime,
                              @Nullable UUID finishedByUuid, @Nullable String rejectReason) {
}
