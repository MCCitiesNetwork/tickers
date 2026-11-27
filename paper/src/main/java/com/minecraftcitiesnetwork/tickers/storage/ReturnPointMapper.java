package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the ReturnPoint table: one saved place per staff member. */
public interface ReturnPointMapper {

    /**
     * Saves the point unless the staff member already has one. The first move for a ticket wins:
     * later moves start from wherever the ticket took them, which is not where they want to go back to.
     *
     * @return 1 when it was saved, 0 when there already was one
     */
    int insertIfAbsent(@NotNull ReturnPointEntity point);

    @NotNull Optional<ReturnPointEntity> select(@NotNull UUID staffUuid);

    /** The same, holding the row until the transaction ends, so that it can be deleted only if it is still this one. */
    @NotNull Optional<ReturnPointEntity> selectForUpdate(@NotNull UUID staffUuid);

    int delete(@NotNull UUID staffUuid);
}
