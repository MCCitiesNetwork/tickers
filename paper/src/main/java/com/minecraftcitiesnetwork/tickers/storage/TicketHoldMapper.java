package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketHold table: a row exists exactly while a ticket is on hold. */
public interface TicketHoldMapper {

    /** @param party who is away: LEAD or OWNER */
    void insert(long ticketId, @NotNull String party, @NotNull Instant startedTime, @NotNull Instant deadline);

    int delete(long ticketId);

    @NotNull Optional<TicketHoldEntity> selectByTicket(long ticketId);

    @NotNull List<TicketHoldEntity> selectAll();

    int touchNotice(long ticketId, @NotNull Instant when);
}
