package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A PointLedger row. Which nullable columns are set depends on the kind. */
record PointLedgerEntity(long id, @NotNull UUID staffUuid, long delta, @NotNull String kind,
                         @Nullable Long ticketId, @Nullable String rewardId, @Nullable UUID actorUuid,
                         @Nullable String note, @NotNull Instant createdTime) {
}
