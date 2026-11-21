package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** What happened when a staff member asked for a named player's ticket. */
public sealed interface SelectResult {

    record Claimed(@NotNull Ticket ticket) implements SelectResult {
    }

    record UnknownPlayer(@NotNull String name) implements SelectResult {
    }

    record NotWaiting(@NotNull UUID owner) implements SelectResult {
    }

    record Refused(@NotNull UUID owner, @NotNull ClaimResult reason) implements SelectResult {
    }
}
