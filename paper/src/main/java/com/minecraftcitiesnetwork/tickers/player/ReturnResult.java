package com.minecraftcitiesnetwork.tickers.player;

import org.jetbrains.annotations.NotNull;

/** What happened when a staff member asked to go back to where they were before a ticket. */
public sealed interface ReturnResult {

    record Returned() implements ReturnResult {
    }

    record Transferring(@NotNull String server) implements ReturnResult {
    }

    record NoReturnPoint() implements ReturnResult {
    }

    /** The place was on a server that network.yml no longer lists. */
    record UnknownServer(@NotNull String server) implements ReturnResult {
    }

    /** The way back could not be handed to the other server right now. The return point is kept. */
    record Unavailable() implements ReturnResult {
    }

    /** The place was in a world that no longer exists. */
    record PlaceGone() implements ReturnResult {
    }
}
