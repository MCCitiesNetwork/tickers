package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * One ticket in the queue staff see.
 *
 * @param position    its 1-based place in the whole queue, whatever filter is applied
 * @param ownerServer the server the owner is on right now, if they are online
 */
public record QueueEntry(@NotNull Ticket ticket, int position, boolean ownerOnline,
                         @NotNull Optional<String> ownerServer) {
}
