package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.player.Place;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Where a player who is being moved to another server should end up once they have joined it. */
public sealed interface Arrival {

    /** Beside another player: a staff member going to a ticket's owner. */
    record ToPlayer(long ticketId, @NotNull UUID target) implements Arrival {
    }

    /** At a saved spot: a staff member going back to where they were. */
    record ToPlace(@NotNull Place place) implements Arrival {
    }
}
