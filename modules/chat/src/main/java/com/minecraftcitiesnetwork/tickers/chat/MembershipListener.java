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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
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

    private final Duration lookupTimeout;
    private final MemberLookups lookups;
    private final MembershipCache cache;
    private final ChatSwitcher switcher;
    private final Executor mainThread;
    private final Logger logger;
    /** Counts lookups as they are started. Main thread only, like everything here. */
    private long started;
    /** How many lookups have not answered yet. */
    private int inTheAir;
    /** For each ticket, the number of its newest lookup that has answered or failed. */
    private final Map<Long, Long> newestBack = new HashMap<>();

    public MembershipListener(@NotNull MemberLookups lookups, @NotNull MembershipCache cache,
                              @NotNull ChatSwitcher switcher, @NotNull Executor mainThread, @NotNull Logger logger) {
        this(lookups, cache, switcher, mainThread, logger, DEFAULT_LOOKUP_TIMEOUT);
    }

    /** @param lookupTimeout how long a lookup may take before it counts as failed */
    MembershipListener(@NotNull MemberLookups lookups, @NotNull MembershipCache cache,
                       @NotNull ChatSwitcher switcher, @NotNull Executor mainThread, @NotNull Logger logger,
                       @NotNull Duration lookupTimeout) {
        this.lookupTimeout = lookupTimeout;
        this.lookups = lookups;
        this.cache = cache;
        this.switcher = switcher;
        this.mainThread = mainThread;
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
        whenBack(this.lookups.ofPlayer(player),
                answer -> answer.members().ifPresent(found -> applyIfNewest(found.ticketId(), number, answer)),
                () -> { });
    }

    private void sync(@NotNull TicketEvent event) {
        lookUp(event.ticket().id(), true);
    }

    /** @param again whether to look once more if this lookup fails */
    private void lookUp(long ticketId, boolean again) {
        long number = begin();
        whenBack(this.lookups.ofTicket(ticketId), answer -> applyIfNewest(ticketId, number, answer), () -> {
            // An older answer still on its way is older than the change this lookup was for.
            this.newestBack.merge(ticketId, number, Math::max);
            if (again) {
                // What is in force may be out of date, and no other event may come to correct it.
                lookUp(ticketId, false);
            }
        });
    }

    /**
     * Acts on a lookup begun with {@link #begin}, on the main thread, and counts it as back
     * whatever happens: an answer that cannot be applied, and a lookup that never answers at all,
     * must not leave it counted as in the air for ever.
     *
     * @param ifFailed what to do when the lookup failed or did not answer in time
     */
    private void whenBack(@NotNull CompletableFuture<Optional<TicketMembers>> lookup,
                          @NotNull Consumer<Answer> apply, @NotNull Runnable ifFailed) {
        lookup.thenCompose(this::named)
                .orTimeout(this.lookupTimeout.toMillis(), TimeUnit.MILLISECONDS)
                .whenCompleteAsync((answer, thrown) -> {
                    try {
                        if (thrown == null) {
                            apply.accept(answer);
                        } else {
                            failed(thrown);
                            ifFailed.run();
                        }
                    } catch (RuntimeException ex) {
                        // Nothing looks at the future this runs in, so it is logged here or nowhere.
                        failed(ex);
                    } finally {
                        end();
                    }
                }, this.mainThread);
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

    /** How many lookups have not answered yet. */
    int waiting() {
        return this.inTheAir;
    }

    /** How many tickets it is keeping a number for. */
    int remembered() {
        return this.newestBack.size();
    }

    private void failed(@NotNull Throwable thrown) {
        this.logger.log(Level.WARNING, "Could not bring ticket chat in line with a ticket.", thrown);
    }
}
