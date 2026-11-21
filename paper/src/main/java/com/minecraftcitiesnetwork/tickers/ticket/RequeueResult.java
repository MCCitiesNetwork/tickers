package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A ticket that went back into the queue. It keeps the time it was opened, so it returns to its
 * original place.
 *
 * @param position its 1-based place in the queue
 * @param released the staff who were handling it and no longer are
 */
public record RequeueResult(@NotNull Ticket ticket, int position, @NotNull List<UUID> released) {

    public RequeueResult {
        released = List.copyOf(released);
    }
}
