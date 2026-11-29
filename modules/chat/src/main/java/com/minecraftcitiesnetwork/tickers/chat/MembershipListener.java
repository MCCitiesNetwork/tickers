package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalatedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHelperJoinedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHelperLeftEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRemovedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRequeuedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps ticket chat in step with tickets. Whatever happened, the ticket's members are read
 * again and the chat is brought in line, so there is one path instead of one per event.
 */
public final class MembershipListener implements Listener {

    /** Far longer than a lookup takes: only one that will never answer runs into it. */
    private static final Duration DEFAULT_LOOKUP_TIMEOUT = Duration.ofSeconds(30);

    /** The wait before a failed lookup is first tried again. It doubles with every failure after that. */
    private static final Duration FIRST_RETRY = Duration.ofSeconds(1);
    /** The longest wait between two tries: a database that is back is noticed within this. */
    private static final Duration LONGEST_RETRY = Duration.ofSeconds(60);

    private final Duration lookupTimeout;
    private final MemberLookups lookups;
    private final MembershipCache cache;
    private final ChatSwitcher switcher;
    private final Predicate<UUID> onThisServer;
    private final Executor mainThread;
    private final Later later;
    private final Logger logger;
    /** Counts lookups as they are started. Main thread only, like everything here. */
    private long started;
    /** How many lookups have neither answered nor been dropped yet. One waiting to be tried again counts. */
    private int inTheAir;
    /** For each ticket, the number of its newest lookup that has answered or failed. */
    private final Map<Long, Long> newestBack = new HashMap<>();
    /** For each player whose lookup on joining is not over yet, the number of the newest one. */
    private final Map<UUID, Long> newestSeed = new HashMap<>();
    /** What cancels each lookup that is waiting to be tried again, by the lookup's number. */
    private final Map<Long, Runnable> retries = new HashMap<>();
    /** Whether the last lookup to come back had failed, so a run of failures is logged once. */
    private boolean failing;
    private boolean closed;

    /**
     * @param onThisServer whether a player is on this server now
     * @param later        runs a retry on the main thread when its wait is over
     */
    public MembershipListener(@NotNull MemberLookups lookups, @NotNull MembershipCache cache,
                              @NotNull ChatSwitcher switcher, @NotNull Predicate<UUID> onThisServer,
                              @NotNull Executor mainThread, @NotNull Later later, @NotNull Logger logger) {
        this(lookups, cache, switcher, onThisServer, mainThread, later, logger, DEFAULT_LOOKUP_TIMEOUT);
    }

    /** @param lookupTimeout how long a lookup may take before it counts as failed */
    MembershipListener(@NotNull MemberLookups lookups, @NotNull MembershipCache cache,
                       @NotNull ChatSwitcher switcher, @NotNull Predicate<UUID> onThisServer,
                       @NotNull Executor mainThread, @NotNull Later later, @NotNull Logger logger,
                       @NotNull Duration lookupTimeout) {
        this.lookupTimeout = lookupTimeout;
        this.lookups = lookups;
        this.cache = cache;
        this.switcher = switcher;
        this.onThisServer = onThisServer;
        this.mainThread = mainThread;
        this.later = later;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClaimed(@NotNull TicketClaimedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTransferred(@NotNull TicketTransferredEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEscalated(@NotNull TicketEscalatedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHelperJoined(@NotNull TicketHelperJoinedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHelperLeft(@NotNull TicketHelperLeftEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClosed(@NotNull TicketClosedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDropped(@NotNull TicketDroppedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemoved(@NotNull TicketRemovedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRequeued(@NotNull TicketRequeuedEvent event) {
        sync(event);
    }

    /** A member who changes server arrives somewhere that may not know their ticket yet. */
    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        seed(event.getPlayer().getUniqueId());
    }

    /** Learns the ticket a player on this server is part of, if any. */
    public void seed(@NotNull UUID player) {
        long number = begin();
        this.newestSeed.put(player, number);
        ask(new Lookup(number, () -> this.lookups.ofPlayer(player),
                answer -> answer.members().ifPresent(found -> applyIfNewest(found.ticketId(), number, answer)),
                () -> { },
                // Someone who has left is looked up when they join again, and that lookup is tried instead
                // of this one: joining twice while the database is down must not leave two being tried.
                () -> this.onThisServer.test(player) && Long.valueOf(number).equals(this.newestSeed.get(player)),
                // Only its own number: a newer lookup for the same player is still being waited for.
                () -> this.newestSeed.remove(player, number)), FIRST_RETRY);
    }

    private void sync(@NotNull TicketEvent event) {
        long ticketId = event.ticket().id();
        long number = begin();
        ask(new Lookup(number, () -> this.lookups.ofTicket(ticketId),
                answer -> applyIfNewest(ticketId, number, answer),
                // An older answer still on its way is older than the change this lookup was for.
                () -> this.newestBack.merge(ticketId, number, Math::max),
                // A newer lookup that is back has answered for this one, or is being tried again itself.
                () -> this.newestBack.getOrDefault(ticketId, 0L) <= number,
                () -> { }), FIRST_RETRY);
    }

    /**
     * One reading of who is on a ticket, from when it is begun until it has answered or been
     * dropped. However often it is tried it keeps its number: every try reads the database after
     * the change the lookup was begun for.
     *
     * @param ask         starts a try
     * @param ifFailed    what to do each time a try failed or did not answer in time
     * @param stillWanted asked before trying again; when it says no, the lookup is dropped
     * @param whenOver    run once, when the lookup has answered or been dropped
     */
    private record Lookup(long number, @NotNull Supplier<CompletableFuture<Optional<TicketMembers>>> ask,
                          @NotNull Consumer<Answer> apply, @NotNull Runnable ifFailed,
                          @NotNull BooleanSupplier stillWanted, @NotNull Runnable whenOver) {
    }

    /**
     * Tries a lookup begun with {@link #begin} and acts on what comes back, on the main thread.
     * A try that fails is made again after a wait, for as long as it fails and is still wanted:
     * what is in force may be out of date, and no other event may come to correct it. A finished
     * ticket gets none, so giving up would leave its members in its chat for good.
     *
     * <p>The lookup is counted as back whatever happens: an answer that cannot be applied, and a
     * lookup that never answers at all, must not leave it counted as in the air for ever.
     *
     * @param retryIn how long to wait before the next try, if this one fails
     */
    private void ask(@NotNull Lookup lookup, @NotNull Duration retryIn) {
        CompletableFuture<Optional<TicketMembers>> asked;
        try {
            asked = lookup.ask().get();
        } catch (RuntimeException ex) {
            asked = CompletableFuture.failedFuture(ex);
        }
        asked.thenCompose(this::named)
                .orTimeout(this.lookupTimeout.toMillis(), TimeUnit.MILLISECONDS)
                .whenCompleteAsync((answer, thrown) -> {
                    boolean waiting = false;
                    try {
                        if (thrown == null) {
                            this.failing = false;
                            lookup.apply().accept(answer);
                        } else {
                            lookupFailed(thrown);
                            lookup.ifFailed().run();
                            waiting = retryLater(lookup, retryIn);
                        }
                    } catch (RuntimeException ex) {
                        // Nothing looks at the future this runs in, so it is logged here or nowhere.
                        failed(ex);
                    } finally {
                        if (!waiting) {
                            over(lookup);
                        }
                    }
                }, this.mainThread);
    }

    /** @return whether the lookup now waits to be tried again; if not, it is over */
    private boolean retryLater(@NotNull Lookup lookup, @NotNull Duration wait) {
        if (this.closed) {
            return false;
        }
        Duration doubled = wait.multipliedBy(2);
        Duration next = doubled.compareTo(LONGEST_RETRY) < 0 ? doubled : LONGEST_RETRY;
        this.retries.put(lookup.number(), this.later.run(wait, () -> {
            // Run although close cancelled it: close has already counted it as back.
            if (this.retries.remove(lookup.number()) == null) {
                return;
            }
            boolean asking = false;
            try {
                if (lookup.stillWanted().getAsBoolean()) {
                    ask(lookup, next);
                    asking = true;
                }
            } catch (RuntimeException ex) {
                failed(ex);
            } finally {
                if (!asking) {
                    over(lookup);
                }
            }
        }));
        return true;
    }

    /**
     * Drops every lookup waiting to be tried again, for when the module stops. A lookup still on
     * its way is not tried again either if it then fails.
     */
    public void close() {
        this.closed = true;
        List<Runnable> cancels = List.copyOf(this.retries.values());
        this.retries.clear();
        // Nothing is tried again from here on, so nothing asks which lookup is a player's newest.
        this.newestSeed.clear();
        for (Runnable cancel : cancels) {
            cancel.run();
            end();
        }
    }

    /** A lookup has answered or been dropped. */
    private void over(@NotNull Lookup lookup) {
        try {
            lookup.whenOver().run();
        } finally {
            end();
        }
    }

    private long begin() {
        this.inTheAir++;
        return ++this.started;
    }

    private void end() {
        this.inTheAir--;
        if (this.inTheAir == 0) {
            // Nothing older can arrive any more, so there is nothing left to compare against.
            this.newestBack.clear();
        }
    }

    /**
     * Applies a lookup's answer unless a lookup started later is already back. Lookups run side
     * by side and answer in any order, and one that started later read the database later: an
     * older answer arriving last would put back members a newer one had removed, and leave them in
     * the chat of a finished ticket.
     */
    private void applyIfNewest(long ticketId, long number, @NotNull Answer answer) {
        if (number < this.newestBack.getOrDefault(ticketId, 0L)) {
            return;
        }
        this.newestBack.put(ticketId, number);
        this.switcher.sync(ticketId, answer.members(), answer.names());
    }

    /** A ticket's members, with the names to announce them by. */
    private record Answer(@NotNull Optional<TicketMembers> members, @NotNull Map<UUID, Optional<String>> names) {
    }

    /**
     * Adds the names of everyone who may be announced: those on the ticket now, and those on it
     * before, who may have left. Looked up here, before the main thread, because finding the name
     * of a player who is not on this server can mean reading a file. Names that cannot be looked
     * up are left out: membership matters more than what someone is called. The same goes for
     * someone who joined and left again while this answer was on its way, who was on the ticket
     * neither before it was asked for nor in it.
     */
    private @NotNull CompletableFuture<Answer> named(@NotNull Optional<TicketMembers> members) {
        Set<UUID> involved = new HashSet<>();
        members.ifPresent(found -> {
            Set<UUID> before = this.cache.membersOf(found.ticketId());
            // Nobody is announced when nobody has joined or left, which is most events.
            if (!before.equals(found.all())) {
                involved.addAll(found.all());
                involved.addAll(before);
            }
        });
        if (involved.isEmpty()) {
            return CompletableFuture.completedFuture(new Answer(members, Map.of()));
        }
        // Composed, so that a resolver that throws counts as a failed lookup too.
        return CompletableFuture.completedFuture(involved).thenCompose(this.lookups::namesOf)
                .exceptionally(thrown -> {
                    this.logger.log(Level.WARNING, "Could not look up names for ticket chat. People who join or"
                            + " leave are shown by short ids.", thrown);
                    return Map.of();
                })
                .thenApply(names -> new Answer(members, names));
    }

    /** How many lookups have neither answered nor been dropped yet. */
    int waiting() {
        return this.inTheAir;
    }

    /** How many tickets it is keeping a number for. */
    int remembered() {
        return this.newestBack.size();
    }

    /** How many players it is keeping the number of a lookup on joining for. */
    int seedsRemembered() {
        return this.newestSeed.size();
    }

    /** How many lookups are waiting to be tried again. */
    int retriesWaiting() {
        return this.retries.size();
    }

    /**
     * Logs the first of a run of failed lookups only. While the database is down every try of
     * every lookup fails, for as long as it stays down.
     */
    private void lookupFailed(@NotNull Throwable thrown) {
        if (!this.failing) {
            this.failing = true;
            this.logger.log(Level.WARNING, "Could not look up who is on a ticket, so its chat may be out of date."
                    + " It is tried again until it works, and not logged again until it has.", thrown);
        }
    }

    private void failed(@NotNull Throwable thrown) {
        this.logger.log(Level.WARNING, "Could not bring ticket chat in line with a ticket.", thrown);
    }
}
