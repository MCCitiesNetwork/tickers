package com.minecraftcitiesnetwork.tickers.notifications;

import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.event.TicketCancelledEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalatedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalationUnavailableEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHeldEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRemovedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRequeuedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;

/**
 * Turns ticket events into notifications. Every server sees every event; this one sends only to
 * the recipients {@link RecipientRouter} says are its own, so nobody is notified twice.
 */
public final class TicketNotifier implements Listener {

    private static final String CONSOLE = "Console";
    private static final Duration DEFAULT_SEND_TIMEOUT = Duration.ofSeconds(30);

    private final Directory directory;
    private final NotificationPort port;
    private final AtomicReference<NoticeTexts> texts;
    private final Clock clock;
    private final Logger logger;
    private final Duration sendTimeout;
    /** New-ticket notifications on their way, from the event until they are stored, by key. */
    private final Map<String, Sending> beingSent = new ConcurrentHashMap<>();

    /**
     * @param stored done once the notification is stored, however long that takes
     * @param waited done once it is stored or has taken too long to wait for
     */
    private record Sending(@NotNull CompletableFuture<Void> stored, @NotNull CompletableFuture<Void> waited) {
    }

    /** @param toldLive whether they are online, and so have the ticket system's own live message */
    private record Recipient(@NotNull UUID player, boolean toldLive) {
    }

    public TicketNotifier(@NotNull Directory directory, @NotNull NotificationPort port,
                          @NotNull AtomicReference<NoticeTexts> texts, @NotNull Clock clock, @NotNull Logger logger) {
        this(directory, port, texts, clock, logger, DEFAULT_SEND_TIMEOUT);
    }

    /** @param sendTimeout how long a clear waits for a new-ticket notification that is on its way */
    TicketNotifier(@NotNull Directory directory, @NotNull NotificationPort port,
                   @NotNull AtomicReference<NoticeTexts> texts, @NotNull Clock clock, @NotNull Logger logger,
                   @NotNull Duration sendTimeout) {
        this.sendTimeout = sendTimeout;
        this.directory = directory;
        this.port = port;
        this.texts = texts;
        this.clock = clock;
        this.logger = logger;
    }

    /** The key of the new-ticket notification, so it can be removed when the ticket moves on. */
    static @NotNull String newTicketKey(long ticketId) {
        return "tickers:new:" + ticketId;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onOpened(@NotNull TicketOpenedEvent event) {
        Ticket ticket = event.ticket();
        long expirySeconds = this.texts.get().expirySeconds();
        Instant expiry = this.clock.instant().plusSeconds(expirySeconds);
        String key = newTicketKey(ticket.id());
        CompletableFuture<Void> stored = toStaff(event, NoticeKind.NEW, "opened", Optional.empty(), key,
                Optional.of(expiry), Map.of());
        // On a copy: the notification itself goes on being sent, and may yet be stored.
        CompletableFuture<Void> waited = stored.copy()
                .orTimeout(this.sendTimeout.toMillis(), TimeUnit.MILLISECONDS)
                .exceptionally(thrown -> {
                    // So a lookup that never answers cannot hold a clear back for ever.
                    this.logger.warning("The new-ticket notification for ticket #" + ticket.id() + " is taking"
                            + " longer than " + this.sendTimeout.toSeconds() + " seconds to send. If the ticket"
                            + " is taken before it arrives, it is removed once it does.");
                    return null;
                });
        Sending sending = new Sending(stored, waited);
        this.beingSent.put(key, sending);
        // Kept until it really is stored, so that a clear after the wait ran out still knows of it.
        // Or until it would have expired, should it never be: there is nothing to clear after that.
        stored.copy().orTimeout(expirySeconds, TimeUnit.SECONDS)
                .whenComplete((sent, thrown) -> this.beingSent.remove(key, sending));
    }

    /** How many new-ticket notifications are on their way. */
    int beingSent() {
        return this.beingSent.size();
    }

    /**
     * Removes a ticket's new-ticket notification, once it is there to remove. A ticket can be
     * claimed while its notification is still being prepared or stored; cleared straight away, it
     * would be stored afterwards and stay in every inbox until it expired. If it takes too long
     * to wait for, it is cleared now, and again when it is stored after all.
     */
    private void clearNewTicket(long ticketId) {
        String key = newTicketKey(ticketId);
        Sending sending = this.beingSent.get(key);
        if (sending == null) {
            this.port.clear(key);
            return;
        }
        sending.waited().thenRun(() -> {
            this.port.clear(key);
            if (!sending.stored().isDone()) {
                sending.stored().whenComplete((sent, thrown) -> this.port.clear(key));
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClaimed(@NotNull TicketClaimedEvent event) {
        // Nobody needs to act on the new-ticket notification any more.
        clearNewTicket(event.ticket().id());
        toPeople(event, NoticeKind.CLAIMED, "claimed", Set.of(event.ticket().owner()), Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTransferred(@NotNull TicketTransferredEvent event) {
        toPeople(event, NoticeKind.CLAIMED, "claimed", Set.of(event.ticket().owner()), Map.of(),
                Map.of("staff", event.to()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelled(@NotNull TicketCancelledEvent event) {
        clearNewTicket(event.ticket().id());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRejected(@NotNull TicketRejectedEvent event) {
        clearNewTicket(event.ticket().id());
        toPeople(event, NoticeKind.ENDED, "rejected", Set.of(event.ticket().owner()),
                Map.of("reason", event.reason()), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemoved(@NotNull TicketRemovedEvent event) {
        clearNewTicket(event.ticket().id());
        toPeople(event, NoticeKind.ENDED, "removed", Set.of(event.ticket().owner()), Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDropped(@NotNull TicketDroppedEvent event) {
        toPeople(event, NoticeKind.ENDED, "dropped", Set.of(event.ticket().owner()), Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClosed(@NotNull TicketClosedEvent event) {
        toPeople(event, NoticeKind.CLOSED, "closed", Set.of(event.ticket().owner()), Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHeld(@NotNull TicketHeldEvent event) {
        Set<UUID> both = new HashSet<>();
        both.add(event.ticket().owner());
        event.ticket().lead().ifPresent(both::add);
        long seconds = Duration.between(this.clock.instant(), event.deadline()).toSeconds();
        toPeople(event, NoticeKind.HOLD, "held", both,
                Map.of("minutes", String.valueOf(Math.max(1, (seconds + 59) / 60))), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRequeued(@NotNull TicketRequeuedEvent event) {
        toPeople(event, NoticeKind.HOLD, "requeued", Set.of(event.ticket().owner()),
                Map.of("position", String.valueOf(event.position())), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEscalated(@NotNull TicketEscalatedEvent event) {
        toPeople(event, NoticeKind.ESCALATION, "escalated", Set.of(event.to()), Map.of("tier", event.tier()),
                Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEscalationUnavailable(@NotNull TicketEscalationUnavailableEvent event) {
        toStaff(event, NoticeKind.ESCALATION, "escalation-wanted", Optional.of(event.tier()),
                uniqueKey(NoticeKind.ESCALATION, event.ticket()), Optional.empty(), Map.of("tier", event.tier()));
    }

    /** To the staff this server is responsible for: those on it, and those offline who were last on it. */
    private @NotNull CompletableFuture<Void> toStaff(@NotNull TicketEvent event, @NotNull NoticeKind kind,
                                                     @NotNull String text, @NotNull Optional<String> tier,
                                                     @NotNull String key, @NotNull Optional<Instant> expiry,
                                                     @NotNull Map<String, String> extra) {
        Ticket ticket = event.ticket();
        // Read now: events are fired on the main thread, and what follows is not.
        Set<UUID> onlineHere = this.directory.onlineStaffHere(tier);
        return this.directory.offlineStaffLastHere(tier).thenCompose(offline -> {
            Set<UUID> recipients = new HashSet<>(RecipientRouter.staffRecipients(this.directory.serverId(),
                    onlineHere, offline));
            // Nobody is notified of their own ticket, or of what they did themselves.
            recipients.remove(ticket.owner());
            event.actor().ifPresent(recipients::remove);
            return values(event, extra, Map.of()).thenCompose(values -> recipients.isEmpty()
                    ? CompletableFuture.<Void>completedFuture(null)
                    : this.port.send(kind, key, expiry, new TicketNotice(text, values), recipients));
        }).exceptionally(thrown -> failed(text, thrown));
    }

    /**
     * To particular people, each only if this server is the one responsible for them. Whoever is
     * online has just been told by the ticket system's own live message, so nothing is pushed to
     * them: how a ticket ended is put in their inbox, and the rest is left out.
     *
     * @param people placeholder values that are players, shown by their current names
     */
    private void toPeople(@NotNull TicketEvent event, @NotNull NoticeKind kind, @NotNull String text,
                          @NotNull Set<UUID> wanted, @NotNull Map<String, String> extra,
                          @NotNull Map<String, UUID> people) {
        Set<UUID> candidates = new HashSet<>(wanted);
        event.actor().ifPresent(candidates::remove);
        List<CompletableFuture<Optional<Recipient>>> checks = candidates.stream().map(this::ifOurs).toList();
        CompletableFuture.allOf(checks.toArray(CompletableFuture[]::new)).thenCompose(done -> {
            Set<UUID> toPush = new HashSet<>();
            Set<UUID> toKeep = new HashSet<>();
            checks.forEach(check -> check.join().ifPresent(recipient -> {
                if (!recipient.toldLive()) {
                    toPush.add(recipient.player());
                } else if (kind.keptInInbox()) {
                    toKeep.add(recipient.player());
                }
            }));
            if (toPush.isEmpty() && toKeep.isEmpty()) {
                return CompletableFuture.completedFuture(null);
            }
            return values(event, extra, people).thenAccept(values -> {
                TicketNotice notice = new TicketNotice(text, values);
                String key = uniqueKey(kind, event.ticket());
                if (!toPush.isEmpty()) {
                    this.port.send(kind, key, Optional.empty(), notice, toPush);
                }
                if (!toKeep.isEmpty()) {
                    this.port.keep(kind, key, notice, toKeep);
                }
            });
        }).exceptionally(thrown -> failed(text, thrown));
    }

    /**
     * The player, if this server is the one that sends to them. When presence cannot say where they
     * are they count as offline: better told twice than not at all.
     */
    private @NotNull CompletableFuture<Optional<Recipient>> ifOurs(@NotNull UUID player) {
        return this.directory.serverOf(player).thenCombine(this.directory.profile(player),
                (server, profile) -> RecipientRouter.sendsTo(this.directory.serverId(), server, profile)
                        ? Optional.of(new Recipient(player, server.isPresent())) : Optional.empty());
    }

    private @NotNull String uniqueKey(@NotNull NoticeKind kind, @NotNull Ticket ticket) {
        return kind.key() + ":" + ticket.id() + ":" + this.clock.instant().toEpochMilli();
    }

    private @NotNull CompletableFuture<Map<String, String>> values(@NotNull TicketEvent event,
                                                                   @NotNull Map<String, String> extra,
                                                                   @NotNull Map<String, UUID> people) {
        Ticket ticket = event.ticket();
        Set<UUID> involved = new HashSet<>(people.values());
        involved.add(ticket.owner());
        event.actor().ifPresent(involved::add);
        return this.directory.namesOf(involved).thenApply(resolved -> {
            Map<String, String> values = new HashMap<>(extra);
            values.put("id", String.valueOf(ticket.id()));
            values.put("owner", NameResolverApi.display(ticket.owner(), resolved));
            values.put("staff", event.actor().map(actor -> NameResolverApi.display(actor, resolved)).orElse(CONSOLE));
            values.put("category", ticket.category());
            values.put("description", ticket.description());
            people.forEach((key, player) -> values.put(key, NameResolverApi.display(player, resolved)));
            return values;
        });
    }

    private Void failed(@NotNull String text, @NotNull Throwable thrown) {
        this.logger.log(Level.WARNING, "Could not send the \"" + text + "\" ticket notification.", thrown);
        return null;
    }
}
