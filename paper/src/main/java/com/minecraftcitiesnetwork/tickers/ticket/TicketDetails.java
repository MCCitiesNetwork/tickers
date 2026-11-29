package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.type.TicketType;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** Looks up what a ticket's type adds to it, such as who a report is about. */
public final class TicketDetails {

    private final TicketRepository repository;
    private final TicketTypes types;
    private final LoggedTasks tasks;

    public TicketDetails(@NotNull TicketRepository repository, @NotNull TicketTypes types,
                         @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.repository = repository;
        this.types = types;
        this.tasks = new LoggedTasks(dbExecutor, logger);
    }

    /** The type's data in the same form its events carry it; empty when the type adds nothing. */
    public @NotNull CompletableFuture<Map<String, String>> of(@NotNull Ticket ticket) {
        return this.tasks.supply("read a ticket's details", () -> this.types.byId(ticket.type())
                .map(type -> load(type, ticket.id())).orElse(Map.of()));
    }

    private <D> @NotNull Map<String, String> load(@NotNull TicketType<D> type, long ticketId) {
        return this.repository.details(type, ticketId).map(type::eventData).orElse(Map.of());
    }
}
