package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Starts and ends a staff member's handling when a ticket event says so, for staff who did
 * nothing themselves: the new lead of a transfer, and anyone released when a ticket ends.
 *
 * <p>An event is not taken at its word. Events from different servers can arrive in another order
 * than the changes were made, so a hand-over can turn up after the ticket has finished, and a
 * release after the staff member has taken their next ticket. What they are handling now is read
 * from the database first, and the event is acted on only if it still holds.
 */
public final class EventEffects {

    private final Function<UUID, CompletableFuture<Optional<Ticket>>> handlingNow;
    private final Executor mainThread;
    private final BiConsumer<UUID, Ticket> start;
    private final Consumer<UUID> stop;
    private final LoggedTasks tasks;

    /**
     * @param handlingNow the ticket a staff member is working on right now, from the database
     * @param start       main thread: starts their effects and takes them to the ticket's owner
     * @param stop        main thread: ends their effects
     */
    public EventEffects(@NotNull Function<UUID, CompletableFuture<Optional<Ticket>>> handlingNow,
                        @NotNull Executor mainThread, @NotNull BiConsumer<UUID, Ticket> start,
                        @NotNull Consumer<UUID> stop, @NotNull Logger logger) {
        this.handlingNow = handlingNow;
        this.mainThread = mainThread;
        this.start = start;
        this.stop = stop;
        this.tasks = new LoggedTasks(mainThread, logger);
    }

    /** An event says this staff member was handed the ticket. */
    public void started(@NotNull UUID staff, @NotNull Ticket ticket) {
        ifStillSo(staff, now -> now.map(Ticket::id).filter(id -> id == ticket.id()).isPresent(),
                "start a staff member's handling of a ticket handed to them", () -> this.start.accept(staff, ticket));
    }

    /** An event says this staff member was released from a ticket. */
    public void ended(@NotNull UUID staff) {
        ifStillSo(staff, Optional::isEmpty, "end a staff member's handling of a ticket",
                () -> this.stop.accept(staff));
    }

    private void ifStillSo(@NotNull UUID staff, @NotNull Function<Optional<Ticket>, Boolean> stillSo,
                           @NotNull String what, @NotNull Runnable act) {
        this.handlingNow.apply(staff)
                .thenApply(stillSo)
                // If the database cannot say, the event is the best there is. Its own failure is logged there.
                .exceptionally(thrown -> true)
                .thenAcceptAsync(holds -> {
                    if (holds) {
                        this.tasks.guard(what, act);
                    }
                }, this.mainThread);
    }
}
