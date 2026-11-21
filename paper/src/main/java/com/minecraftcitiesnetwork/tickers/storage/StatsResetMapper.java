package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Vendor-neutral contract for the StatsReset table: stats count only ratings after the reset time. */
public interface StatsResetMapper {

    /** @param resetByUuid who reset the stats; null for the console */
    void upsert(@NotNull UUID staffUuid, @NotNull Instant resetTime, @Nullable UUID resetByUuid);
}
