package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A PlayerProfile row. staffTier is null for staff with no tier, and for non-staff. */
record PlayerProfileEntity(@NotNull UUID playerUuid, @NotNull String name, @NotNull String nameLower,
                           @NotNull String lastServer, @NotNull Instant lastSeenTime, boolean isStaff,
                           @Nullable String staffTier) {
}
