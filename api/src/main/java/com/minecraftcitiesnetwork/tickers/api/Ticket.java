package com.minecraftcitiesnetwork.tickers.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A snapshot of one ticket. Only UUIDs identify players; look names up when showing them.
 *
 * @param type     the ticket type's id, such as {@code help} or {@code report}
 * @param category the help-menu category the ticket was opened under
 * @param lead     the staff member leading the ticket right now, if any
 */
public record Ticket(long id, @NotNull String type, @NotNull String category, @NotNull UUID owner,
                     @NotNull String description, @NotNull String originServer, @NotNull Instant openedTime,
                     @NotNull TicketStage stage, @NotNull Optional<UUID> lead) {
}
