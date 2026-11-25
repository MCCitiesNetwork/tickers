package com.minecraftcitiesnetwork.tickers.player;

import org.jetbrains.annotations.NotNull;

/** What happened when a staff member asked to be taken to a ticket's owner. */
public sealed interface MoveResult {

    /** The owner is on this server, and the staff member is now beside them. */
    record Teleported() implements MoveResult {
    }

    /** The staff member is being sent to the owner's server, where they will be taken to the owner. */
    record Transferring(@NotNull String server) implements MoveResult {
    }

    record OwnerOffline() implements MoveResult {
    }

    /** The owner is on a server that network.yml does not list, so there is no address to send anyone to. */
    record UnknownServer(@NotNull String server) implements MoveResult {
    }

    /**
     * The staff member cannot be taken to the owner right now: Redis is unreachable or has only
     * just come back, so where the owner is cannot be found out, or the destination could not be
     * handed to the owner's server.
     */
    record Unavailable() implements MoveResult {
    }
}
