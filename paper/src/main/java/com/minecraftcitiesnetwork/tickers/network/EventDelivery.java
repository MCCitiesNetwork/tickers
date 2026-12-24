package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.event.PointsEarnedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketCancelledEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalatedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalationUnavailableEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHeldEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHelperJoinedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHelperLeftEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRemovedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRequeuedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketResumedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketSuspendedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketUnsuspendedEvent;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns a ticket event into what this server's players see and hear, then fires the matching
 * api event. It runs on every server for every event, and each server serves only its own
 * players, so every player is told once wherever they are.
 *
 * <p>The player a ticket is about, such as a reported player, is never sent anything.
 *
 * <p>The notifications module relies on the messages sent here: when one tells an owner or handler
 * something, it does not also push them a notification while they are online.
 */
public final class EventDelivery {

    /** Long enough for a slow database, short enough that one stuck lookup does not stall alerts. */
    static final Duration DEFAULT_LOOKUP_TIMEOUT = Duration.ofSeconds(5);
    /** How many name lookups in a row must work before a run of failures counts as over. */
    static final int LOOKUPS_TO_RECOVER = 3;

    private final LocalPlayers players;
    private final MessageContainer messages;
    private final NameResolver names;
    private final AtomicReference<TicketSettings> settings;
    private final Function<String, Component> categoryLabel;
    private final Consumer<TicketEvent> firer;
    private final String serverId;
    private final Executor mainThread;
    private final Clock clock;
    private final Consumer<UUID> handlingEnded;
    private final Predicate<UUID> onDuty;
    private final BiConsumer<UUID, Ticket> handlingStarted;
    private final Function<String, Component> tierLabel;
    private final Logger logger;
    private final Duration lookupTimeout;
    /** Guards the two fields after it. */
    private final Object lookupHealth = new Object();
    private boolean namesFailing;
    private int workedInARow;
    private final Object deliveryOrder = new Object();
    /** Done once the latest event has been handed to the main thread. Guarded by {@link #deliveryOrder}. */
    private CompletableFuture<Void> lastHandedOver = CompletableFuture.completedFuture(null);

    /**
     * @param categoryLabel how a category id is shown, in its own colour
     * @param firer         fires an api event; {@code Bukkit.getPluginManager()::callEvent} in production
     * @param handlingEnded told, on the main thread, of a staff member on this server who stopped
     *                      handling a ticket without doing anything themselves, so their effects end
     * @param onDuty        whether a staff member is taking tickets; off-duty staff get no staff alerts
     * @param handlingStarted told, on the main thread, of a staff member on this server who was handed a
     *                      ticket by someone else, so their effects start and they go to the owner
     * @param tierLabel     how a staff tier's id is shown
     */
    public EventDelivery(@NotNull LocalPlayers players, @NotNull MessageContainer messages,
                         @NotNull NameResolver names, @NotNull AtomicReference<TicketSettings> settings,
                         @NotNull Function<String, Component> categoryLabel, @NotNull Consumer<TicketEvent> firer,
                         @NotNull String serverId, @NotNull Executor mainThread, @NotNull Clock clock,
                         @NotNull Consumer<UUID> handlingEnded, @NotNull Predicate<UUID> onDuty,
                         @NotNull BiConsumer<UUID, Ticket> handlingStarted,
                         @NotNull Function<String, Component> tierLabel, @NotNull Logger logger) {
        this(players, messages, names, settings, categoryLabel, firer, serverId, mainThread, clock, handlingEnded,
                onDuty, handlingStarted, tierLabel, logger, DEFAULT_LOOKUP_TIMEOUT);
    }

    /** @param lookupTimeout how long a name lookup may take before the event is delivered without names */
    EventDelivery(@NotNull LocalPlayers players, @NotNull MessageContainer messages,
                  @NotNull NameResolver names, @NotNull AtomicReference<TicketSettings> settings,
                  @NotNull Function<String, Component> categoryLabel, @NotNull Consumer<TicketEvent> firer,
                  @NotNull String serverId, @NotNull Executor mainThread, @NotNull Clock clock,
                  @NotNull Consumer<UUID> handlingEnded, @NotNull Predicate<UUID> onDuty,
                  @NotNull BiConsumer<UUID, Ticket> handlingStarted,
                  @NotNull Function<String, Component> tierLabel, @NotNull Logger logger,
                  @NotNull Duration lookupTimeout) {
        this.players = players;
        this.messages = messages;
        this.names = names;
        this.settings = settings;
        this.categoryLabel = categoryLabel;
        this.firer = firer;
        this.serverId = serverId;
        this.mainThread = mainThread;
        this.clock = clock;
        this.handlingEnded = handlingEnded;
        this.onDuty = onDuty;
        this.handlingStarted = handlingStarted;
        this.tierLabel = tierLabel;
        this.logger = logger;
        this.lookupTimeout = lookupTimeout;
    }

    /**
     * Looks up the names the event needs, then delivers on the main thread. Safe from any thread.
     *
     * <p>Events are delivered in the order they arrive here, whichever lookup finishes first. A
     * service publishes a run of events from one thread, and Redis hands them over in order, so that
     * is the order they happened in.
     */
    public void deliver(@NotNull TicketEventMessage message) {
        Set<UUID> toResolve = new HashSet<>();
        toResolve.add(message.ticket().owner());
        message.ticket().lead().ifPresent(toResolve::add);
        reported(message).ifPresent(toResolve::add);
        for (String key : List.of(TicketEventMessage.FROM, TicketEventMessage.TO, TicketEventMessage.HELPER)) {
            toResolve.addAll(message.uuids(key));
        }
        // Started now, so lookups overlap; each is only handed on once the one before it has been.
        CompletableFuture<Map<UUID, Optional<String>>> lookup = namesFor(toResolve);
        synchronized (this.deliveryOrder) {
            // The main thread runs what it is given in the order given, so the chain need not wait
            // for a delivery to run, only for it to be handed over.
            this.lastHandedOver = this.lastHandedOver
                    .thenCombine(lookup, (previous, resolved) -> resolved)
                    .thenAccept(resolved -> this.mainThread.execute(() -> deliverLogged(message, resolved)))
                    // Never left failed: the next event is chained onto this one.
                    .exceptionally(thrown -> {
                        logUndelivered(message, thrown);
                        return null;
                    });
        }
    }

    private void deliverLogged(@NotNull TicketEventMessage message, @NotNull Map<UUID, Optional<String>> resolved) {
        try {
            deliverNow(message, resolved);
        } catch (RuntimeException ex) {
            logUndelivered(message, ex);
        }
    }

    private void logUndelivered(@NotNull TicketEventMessage message, @NotNull Throwable thrown) {
        this.logger.log(Level.SEVERE, "Could not deliver a " + message.type() + " ticket event.",
                LoggedTasks.cause(thrown));
    }

    /** The names, or none of them when the lookup fails: an event is delivered either way. */
    private @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesFor(@NotNull Set<UUID> players) {
        // Composed, so that a resolver that throws counts as a failed lookup too.
        return CompletableFuture.completedFuture(players).thenCompose(this.names::namesOf)
                // Another plugin may be answering, and deliveries wait for each other.
                .orTimeout(this.lookupTimeout.toMillis(), TimeUnit.MILLISECONDS)
                .whenComplete((resolved, thrown) -> noteLookup(thrown))
                .exceptionally(thrown -> Map.of());
    }

    /**
     * One warning for a run of failed lookups, not one for each event. The run is over only once
     * several lookups in a row have worked: when lookups take about as long as they are allowed,
     * some fail and some do not, and each change would otherwise be logged.
     */
    private void noteLookup(@Nullable Throwable thrown) {
        boolean recovered = false;
        boolean newlyFailing = false;
        synchronized (this.lookupHealth) {
            if (thrown != null) {
                newlyFailing = !this.namesFailing;
                this.namesFailing = true;
                this.workedInARow = 0;
            } else if (this.namesFailing && ++this.workedInARow >= LOOKUPS_TO_RECOVER) {
                this.namesFailing = false;
                recovered = true;
            }
        }
        if (recovered) {
            this.logger.info("Names can be looked up again. Ticket alerts show them as usual.");
        } else if (newlyFailing) {
            // Logged where it happened, its cause is in the log already.
            this.logger.log(Level.WARNING, "Could not look up the names for a ticket event. Until it works"
                    + " again, alerts show short ids in their place.", LoggedTasks.unloggedCause(thrown).orElse(null));
        }
    }

    private void deliverNow(@NotNull TicketEventMessage message, @NotNull Map<UUID, Optional<String>> resolved) {
        Ticket ticket = message.ticket();
        boolean local = message.originServer().equals(this.serverId);
        String ownerName = message.actor().filter(ticket.owner()::equals).flatMap(actor -> message.actorName())
                .orElseGet(() -> Names.display(ticket.owner(), resolved));
        // The acting staff member: their name travels with the event, since they were online there.
        String staffName = message.actorName().orElseGet(() -> ticket.lead()
                .map(lead -> Names.display(lead, resolved)).orElse(""));
        String waiting = String.valueOf(message.waitingCount());
        switch (message.type()) {
            case OPENED -> {
                Component alert = this.messages.messageFor(MessageKeys.ALERT_OPENED,
                        MessageContainer.value("owner", ownerName),
                        MessageContainer.markup("category", this.categoryLabel.apply(ticket.category())),
                        MessageContainer.value("waiting", waiting),
                        MessageContainer.markup("details", details(message, resolved)));
                String sound = this.settings.get().newTicketSound();
                for (UUID staff : localStaffExcept(ticket.owner())) {
                    send(staff, alert);
                    if (!sound.isEmpty()) {
                        this.players.playSound(staff, sound);
                    }
                }
                this.firer.accept(new TicketOpenedEvent(ticket, message.actor(), local));
            }
            case CLAIMED -> {
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_CLAIMED_OWNER,
                        MessageContainer.value("staff", staffName)));
                Component alert = this.messages.messageFor(MessageKeys.ALERT_CLAIMED_STAFF,
                        MessageContainer.value("staff", staffName), MessageContainer.value("owner", ownerName),
                        MessageContainer.value("waiting", waiting));
                // The claimer already has their own reply, and the owner their own message.
                for (UUID staff : localStaffExcept(ticket.owner())) {
                    if (!message.actor().map(staff::equals).orElse(false)) {
                        send(staff, alert);
                    }
                }
                this.firer.accept(new TicketClaimedEvent(ticket, message.actor(), local));
            }
            case REJECTED -> {
                String reason = message.data().getOrDefault(TicketEventMessage.REASON, "");
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_REJECTED_OWNER,
                        MessageContainer.value("reason", reason)));
                this.firer.accept(new TicketRejectedEvent(ticket, message.actor(), local, reason));
            }
            case DROPPED -> {
                releaseHelpers(message, ownerName);
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_DROPPED_OWNER,
                        MessageContainer.value("staff", staffName)));
                this.firer.accept(new TicketDroppedEvent(ticket, message.actor(), local));
            }
            case CLOSED -> {
                releaseHelpers(message, ownerName);
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_CLOSED_OWNER,
                        MessageContainer.value("staff", staffName)));
                this.firer.accept(new TicketClosedEvent(ticket, message.actor(), local,
                        message.uuids(TicketEventMessage.CREDITED)));
            }
            case CANCELLED -> this.firer.accept(new TicketCancelledEvent(ticket, message.actor(), local));
            case POINTS_EARNED -> {
                UUID earner = UUID.fromString(message.data().get(TicketEventMessage.STAFF));
                String points = message.data().getOrDefault(TicketEventMessage.POINTS, "0");
                String balance = message.data().getOrDefault(TicketEventMessage.BALANCE, "0");
                send(earner, this.messages.messageFor(MessageKeys.POINTS_EARNED,
                        MessageContainer.value("points", points), MessageContainer.value("balance", balance)));
                this.firer.accept(new PointsEarnedEvent(ticket, local, earner, Long.parseLong(points),
                        Long.parseLong(balance)));
            }
            case TRANSFERRED -> {
                UUID from = UUID.fromString(message.data().get(TicketEventMessage.FROM));
                UUID to = UUID.fromString(message.data().get(TicketEventMessage.TO));
                String toName = Names.display(to, resolved);
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_CLAIMED_OWNER,
                        MessageContainer.value("staff", toName)));
                handOver(ticket, to, this.messages.messageFor(MessageKeys.TRANSFER_RECEIVED,
                        MessageContainer.value("from", staffName), MessageContainer.value("owner", ownerName)));
                Component alert = this.messages.messageFor(MessageKeys.ALERT_CLAIMED_STAFF,
                        MessageContainer.value("staff", toName), MessageContainer.value("owner", ownerName),
                        MessageContainer.value("waiting", waiting));
                // Both of them, and the owner, have their own message.
                for (UUID staff : localStaffExcept(ticket.owner())) {
                    if (!staff.equals(from) && !staff.equals(to)) {
                        send(staff, alert);
                    }
                }
                this.firer.accept(new TicketTransferredEvent(ticket, message.actor(), local, from, to));
            }
            case ESCALATED -> {
                UUID from = UUID.fromString(message.data().get(TicketEventMessage.FROM));
                UUID to = UUID.fromString(message.data().get(TicketEventMessage.TO));
                String tier = message.data().getOrDefault(TicketEventMessage.TIER, "");
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_ESCALATED_OWNER,
                        MessageContainer.value("staff", Names.display(to, resolved)),
                        MessageContainer.markup("tier", this.tierLabel.apply(tier))));
                handOver(ticket, to, this.messages.messageFor(MessageKeys.ESCALATE_RECEIVED,
                        MessageContainer.value("from", staffName), MessageContainer.value("owner", ownerName)));
                this.firer.accept(new TicketEscalatedEvent(ticket, message.actor(), local, from, to, tier));
            }
            case HELPER_JOINED, HELPER_LEFT -> {
                UUID helper = UUID.fromString(message.data().get(TicketEventMessage.HELPER));
                boolean joined = message.type() == TicketEventType.HELPER_JOINED;
                // The helper's name travels with the event: they are its actor.
                Component alert = this.messages.messageFor(
                        joined ? MessageKeys.ALERT_HELPER_JOINED : MessageKeys.ALERT_HELPER_LEFT,
                        MessageContainer.value("helper", message.actorName()
                                .orElseGet(() -> Names.display(helper, resolved))));
                send(ticket.owner(), alert);
                ticket.lead().ifPresent(lead -> send(lead, alert));
                this.firer.accept(joined ? new TicketHelperJoinedEvent(ticket, message.actor(), local, helper)
                        : new TicketHelperLeftEvent(ticket, message.actor(), local, helper));
            }
            // The lead has the reply to their own command. Staff of that tier, online or not, are reached
            // through the notification system, which listens for this event: a live message here would
            // tell those online twice.
            case ESCALATION_UNAVAILABLE -> this.firer.accept(new TicketEscalationUnavailableEvent(ticket,
                    message.actor(), local, message.data().getOrDefault(TicketEventMessage.TIER, "")));
            case HELD -> {
                sendHoldNotice(message, ownerName, staffName);
                boolean leadAway = HoldParty.LEAD.name().equals(message.data().get(TicketEventMessage.PARTY));
                this.firer.accept(new TicketHeldEvent(ticket, message.actor(), local, leadAway, deadline(message)));
            }
            // Only tells whoever is waiting how long is left: nothing happened to the ticket.
            case HELD_REMINDER -> sendHoldNotice(message, ownerName, staffName);
            case RESUMED -> {
                Component alert = this.messages.messageFor(MessageKeys.ALERT_RESUMED);
                send(ticket.owner(), alert);
                ticket.lead().ifPresent(lead -> send(lead, alert));
                this.firer.accept(new TicketResumedEvent(ticket, message.actor(), local));
            }
            case REQUEUED -> {
                String position = message.data().getOrDefault(TicketEventMessage.POSITION, "1");
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_REQUEUED_OWNER,
                        MessageContainer.value("position", position)));
                release(message, this.messages.messageFor(MessageKeys.ALERT_REQUEUED_HANDLER,
                        MessageContainer.value("owner", ownerName)));
                this.firer.accept(new TicketRequeuedEvent(ticket, message.actor(), local, Integer.parseInt(position)));
            }
            case SUSPENDED -> {
                // An owner who suspended it themselves already has their reply.
                if (message.actor().isEmpty()) {
                    send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_SUSPENDED));
                }
                this.firer.accept(new TicketSuspendedEvent(ticket, message.actor(), local));
            }
            case UNSUSPENDED -> {
                String position = message.data().getOrDefault(TicketEventMessage.POSITION, "1");
                if (message.actor().isEmpty()) {
                    send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_UNSUSPENDED,
                            MessageContainer.value("position", position)));
                }
                this.firer.accept(new TicketUnsuspendedEvent(ticket, message.actor(), local,
                        Integer.parseInt(position)));
            }
            case REMOVED -> {
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_REMOVED));
                release(message, this.messages.messageFor(MessageKeys.ALERT_REMOVED_HANDLER,
                        MessageContainer.value("owner", ownerName)));
                this.firer.accept(new TicketRemovedEvent(ticket, message.actor(), local));
            }
        }
    }

    /** Tells whoever is still here that the other is away, and how long the ticket stays on hold. */
    private void sendHoldNotice(@NotNull TicketEventMessage message, @NotNull String ownerName,
                                @NotNull String leadName) {
        Ticket ticket = message.ticket();
        long secondsLeft = Duration.between(this.clock.instant(), deadline(message)).toSeconds();
        // Rounded up: never promise less time than there is.
        String minutes = String.valueOf(Math.max(1, (secondsLeft + 59) / 60));
        if (HoldParty.LEAD.name().equals(message.data().get(TicketEventMessage.PARTY))) {
            send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_HELD_LEAD_AWAY,
                    MessageContainer.value("staff", leadName), MessageContainer.value("minutes", minutes)));
        } else {
            ticket.lead().ifPresent(lead -> send(lead, this.messages.messageFor(MessageKeys.ALERT_HELD_OWNER_AWAY,
                    MessageContainer.value("owner", ownerName), MessageContainer.value("minutes", minutes))));
        }
    }

    private @NotNull Instant deadline(@NotNull TicketEventMessage message) {
        String deadline = message.data().get(TicketEventMessage.DEADLINE);
        return deadline == null ? this.clock.instant() : Instant.parse(deadline);
    }

    /** Tells a staff member on this server that a ticket is now theirs, and starts their handling of it. */
    private void handOver(@NotNull Ticket ticket, @NotNull UUID to, @NotNull Component alert) {
        if (this.players.audience(to).isPresent()) {
            send(to, alert);
            this.handlingStarted.accept(to, ticket);
        }
    }

    /** The helpers of a ticket that has just finished stop handling it, wherever they are. */
    private void releaseHelpers(@NotNull TicketEventMessage message, @NotNull String ownerName) {
        release(message, this.messages.messageFor(MessageKeys.ALERT_HELPER_ENDED,
                MessageContainer.value("owner", ownerName)));
    }

    /** Ends handling for the released staff who are on this server, and tells them why. */
    private void release(@NotNull TicketEventMessage message, @NotNull Component alert) {
        for (UUID staff : message.uuids(TicketEventMessage.RELEASED)) {
            if (this.players.audience(staff).isEmpty()) {
                continue;
            }
            this.handlingEnded.accept(staff);
            // Staff who did it themselves already have their reply.
            if (!message.actor().map(staff::equals).orElse(false)) {
                send(staff, alert);
            }
        }
    }

    /** The description as plain text, plus what the ticket's type adds, such as who was reported. */
    private @NotNull Component details(@NotNull TicketEventMessage message,
                                       @NotNull Map<UUID, Optional<String>> resolved) {
        // Component.text never parses its content, so whatever a player typed is shown as typed.
        Component details = Component.text(message.ticket().description());
        Optional<UUID> reported = reported(message);
        if (reported.isPresent()) {
            Component line = this.messages.messageFor(MessageKeys.REPORT_REPORTED_LINE,
                    MessageContainer.value("reported", Names.display(reported.get(), resolved)));
            details = message.ticket().description().isEmpty() ? line
                    : details.append(Component.newline()).append(line);
        }
        return details;
    }

    private static @NotNull Optional<UUID> reported(@NotNull TicketEventMessage message) {
        return Optional.ofNullable(message.data().get(ReportType.REPORTED_FIELD)).map(UUID::fromString);
    }

    /** The staff on this server who are on duty, which is who staff alerts go to. */
    private @NotNull Set<UUID> localStaffExcept(@NotNull UUID excluded) {
        Set<UUID> staff = new HashSet<>();
        for (UUID player : this.players.online()) {
            if (!player.equals(excluded) && this.players.hasPermission(player, Permissions.STAFF)
                    && this.onDuty.test(player)) {
                staff.add(player);
            }
        }
        return staff;
    }

    private void send(@NotNull UUID player, @NotNull Component message) {
        this.players.audience(player).ifPresent(audience -> audience.sendMessage(message));
    }
}
