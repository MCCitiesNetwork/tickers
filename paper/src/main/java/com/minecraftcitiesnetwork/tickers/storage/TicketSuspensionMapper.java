package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketSuspension table: a row exists exactly while a ticket is suspended. */
public interface TicketSuspensionMapper {

    /** @param mode AUTO when the system suspended it, MANUAL when its owner did */
    void insert(long ticketId, @NotNull String mode, @NotNull Instant startedTime);

    int delete(long ticketId);

    /** How the ticket was suspended; empty when it is not suspended. */
    @NotNull Optional<String> selectMode(long ticketId);

    /** Automatically suspended tickets whose owner is no longer leading or helping on anything. */
    @NotNull List<Long> selectAutoResumable();
}
