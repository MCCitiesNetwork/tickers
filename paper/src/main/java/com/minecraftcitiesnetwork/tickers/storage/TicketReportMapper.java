package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketReport table: the details of the report ticket type. */
public interface TicketReportMapper {

    void insert(long ticketId, @NotNull UUID reportedUuid);

    @NotNull Optional<UUID> selectReported(long ticketId);
}
