package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Vendor-neutral contract for the PointLedger table: every change to a balance, never edited. */
public interface PointLedgerMapper {

    void insert(@NotNull UUID staffUuid, long delta, @NotNull String kind, @Nullable Long ticketId,
                @Nullable String rewardId, @Nullable UUID actorUuid, @Nullable String note,
                @NotNull Instant createdTime);

    /** One staff member's entries, newest first. */
    @NotNull List<PointLedgerEntity> selectByStaff(@NotNull UUID staffUuid, int offset, int limit);

    /** Every purchase, newest first. */
    @NotNull List<PointLedgerEntity> selectPurchases(int offset, int limit);
}
