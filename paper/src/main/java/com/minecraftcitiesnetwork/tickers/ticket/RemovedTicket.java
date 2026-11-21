package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A ticket that staff removed.
 *
 * @param released the staff who were handling it and no longer are
 */
public record RemovedTicket(@NotNull Ticket ticket, @NotNull List<UUID> released) {

    public RemovedTicket {
        released = List.copyOf(released);
    }
}
