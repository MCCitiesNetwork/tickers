package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the StaffDuty table: a row means that staff member is off duty. */
public interface StaffDutyMapper {

    void upsert(@NotNull UUID staffUuid, @NotNull Instant offUntil);

    /** @return 1 when they were off duty, 0 when they were already on duty */
    int delete(@NotNull UUID staffUuid);

    @NotNull Optional<Instant> selectOffUntil(@NotNull UUID staffUuid);

    @NotNull List<StaffDutyEntity> selectAll();

    /** Staff whose time off duty has run out. */
    @NotNull List<UUID> selectExpired(@NotNull Instant now);

    /**
     * Ends a staff member's time off duty only if it has run out. Every server sweeps for these, and
     * the one whose delete returns 1 announces it.
     */
    int deleteIfExpired(@NotNull UUID staffUuid, @NotNull Instant now);
}
