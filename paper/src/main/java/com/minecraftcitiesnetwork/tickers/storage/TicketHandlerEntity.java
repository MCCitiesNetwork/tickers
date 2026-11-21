package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A TicketHandler row. leftTime is null while the staff member is still on the ticket. */
record TicketHandlerEntity(long id, long ticketId, @NotNull UUID staffUuid, @NotNull String role,
                           @NotNull Instant joinedTime, @Nullable Instant leftTime) {
}
