package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.network.Whereabouts;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * One ticket in the queue staff see.
 *
 * @param position its 1-based place in the whole queue, whatever filter is applied
 * @param owner    where the owner is right now, as far as presence can tell
 */
public record QueueEntry(@NotNull Ticket ticket, int position, @NotNull Whereabouts owner) {

    /** The server the owner is on right now, if presence lists them. */
    public @NotNull Optional<String> ownerServer() {
        return this.owner instanceof Whereabouts.Present present ? Optional.of(present.entry().server())
                : Optional.empty();
    }

    /** The message for the mark beside the owner. It says offline only when presence really does. */
    public @NotNull String ownerMarkKey() {
        return switch (this.owner) {
            case Whereabouts.Present ignored -> MessageKeys.LIST_ONLINE;
            case Whereabouts.Absent ignored -> MessageKeys.LIST_OFFLINE;
            case Whereabouts.Unknown ignored -> MessageKeys.LIST_UNKNOWN;
        };
    }

    /** The message that stands in for the owner's server when presence does not list them. */
    public @NotNull String noServerKey() {
        return this.owner instanceof Whereabouts.Absent ? MessageKeys.LIST_NO_SERVER : MessageKeys.LIST_UNKNOWN_SERVER;
    }
}
