package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import java.time.Instant;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * Why and until when a ticket is on hold.
 *
 * @param party      whose absence caused the hold
 * @param deadline   when the ticket returns to the queue unless they come back
 * @param lastNotice when the other party was last told how long is left; empty before the first reminder
 */
public record HoldInfo(@NotNull HoldParty party, @NotNull Instant startedTime, @NotNull Instant deadline,
                       @NotNull Optional<Instant> lastNotice) {
}
