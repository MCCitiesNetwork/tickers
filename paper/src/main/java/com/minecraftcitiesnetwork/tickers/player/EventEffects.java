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
import java.util.function.Predicate;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Starts and ends a staff member's handling: when a ticket event says so, for staff who did
 * nothing themselves (the new lead of a transfer, anyone released when a ticket ends), and when a
 * command ends it for the staff member who ran it.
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
        // If the database cannot say, nothing is started: effects given on a guess for a ticket that
        // has finished would never be taken away again.
        ifStillSo(staff, now -> now.filter(theirs -> theirs.id() == ticket.id()).isPresent(), false,
                "start a staff member's handling of a ticket handed to them", () -> this.start.accept(staff, ticket));
    }

    /**
     * This staff member stopped handling a ticket: an event says they were released from one, or
     * they have just finished, left or handed one over themselves. Their effects end only if they
     * are handling nothing else, since someone can lead one ticket and help on another.
     */
    public void ended(@NotNull UUID staff) {
        // If the database cannot say, they are ended: a claim gives them back.
        ifStillSo(staff, Optional::isEmpty, true, "end a staff member's handling of a ticket",
                () -> this.stop.accept(staff));
    }

    /** @param ifUnknown whether to act when what they are handling cannot be read; that failure is logged where it happens */
    private void ifStillSo(@NotNull UUID staff, @NotNull Predicate<Optional<Ticket>> stillSo, boolean ifUnknown,
                           @NotNull String what, @NotNull Runnable act) {
        this.handlingNow.apply(staff)
                .thenApply(stillSo::test)
                .exceptionally(thrown -> ifUnknown)
                .thenAcceptAsync(holds -> {
                    if (holds) {
                        this.tasks.guard(what, act);
                    }
                }, this.mainThread);
    }
}
