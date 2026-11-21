package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** What a player is told when they ask about their ticket. */
public sealed interface StatusResult {

    record NoTicket() implements StatusResult {
    }

    record Waiting(@NotNull Ticket ticket, int position) implements StatusResult {
    }

    record InProgress(@NotNull Ticket ticket, @NotNull UUID lead) implements StatusResult {
    }

    /** The player's ticket is in a stage with no wording of its own. */
    record Other(@NotNull Ticket ticket) implements StatusResult {
    }

    /** The staff member is leading this ticket. */
    record StaffLeading(@NotNull Ticket ticket) implements StatusResult {
    }

    /** A staff member with no ticket of their own, leading none. */
    record StaffIdle() implements StatusResult {
    }
}
