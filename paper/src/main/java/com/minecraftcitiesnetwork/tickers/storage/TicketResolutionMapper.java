package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketResolution table: how each finished ticket ended. */
public interface TicketResolutionMapper {

    void insert(@NotNull TicketResolutionEntity resolution);

    @NotNull Optional<TicketResolutionEntity> selectByTicket(long ticketId);

    int countFinishedSince(@NotNull Instant since);

    int countFinished();
}
