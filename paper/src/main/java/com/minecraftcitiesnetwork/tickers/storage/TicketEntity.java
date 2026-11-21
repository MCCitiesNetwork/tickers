package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A Ticket row. Package-private: nullable columns never leave the storage package. */
record TicketEntity(long id, @NotNull String type, @NotNull String category, @NotNull UUID ownerUuid,
                    @NotNull String description, @NotNull String originServer, @NotNull Instant openedTime,
                    @Nullable String limitKey, @NotNull String stage) {
}
