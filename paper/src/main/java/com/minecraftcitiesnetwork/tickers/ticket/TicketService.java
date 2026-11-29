package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.network.EventBus;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.TicketEventMessage;
import com.minecraftcitiesnetwork.tickers.network.TicketEventType;
import com.minecraftcitiesnetwork.tickers.network.Whereabouts;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.sweep.HoldInfo;
import com.minecraftcitiesnetwork.tickers.type.TicketType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * What commands and dialogs call. Each method runs its database work on the database executor
 * and publishes an event only when its change won, so an event happens once on the network.
 *
 * <p>A returned future fails only for a broken database or similar; the cause is already logged.
 */
public final class TicketService {

    /** How many waiting tickets "next" looks at in one go while searching for one it can take. */
    private static final int NEXT_BATCH = 20;

    private final TicketTransitions transitions;
    private final TicketRepository repository;
    private final NameResolver names;
    private final Presence presence;
    private final EventBus bus;
    private final AtomicReference<TicketSettings> settings;
    private final String serverId;
    private final Clock clock;
    private final Executor dbExecutor;
    private final LoggedTasks tasks;

    public TicketService(@NotNull TicketTransitions transitions, @NotNull TicketRepository repository,
                         @NotNull NameResolver names, @NotNull Presence presence, @NotNull EventBus bus,
                         @NotNull AtomicReference<TicketSettings> settings, @NotNull String serverId,
                         @NotNull Clock clock, @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.transitions = transitions;
        this.repository = repository;
        this.names = names;
        this.presence = presence;
        this.bus = bus;
        this.settings = settings;
        this.serverId = serverId;
        this.clock = clock;
        this.dbExecutor = dbExecutor;
        this.tasks = new LoggedTasks(dbExecutor, logger);
    }

    /** Opens a ticket whose request the type has already validated. */
    public <D> @NotNull CompletableFuture<OpenResult> open(@NotNull TicketType<D> type, @NotNull D details,
                                                           @NotNull String description, @NotNull UUID owner,
                                                           @NotNull String category, @NotNull String ownerName) {
        return this.tasks.supply("open a ticket", () -> {
            if (!mayOpenWithoutStaff()) {
                return new OpenResult.NoStaff();
            }
            long cooldown = this.settings.get().type(type.id()).cooldownSeconds();
            OpenResult result = this.transitions.open(type, details, owner, category, description, this.serverId,
                    cooldown);
            if (result instanceof OpenResult.Opened opened) {
                publish(TicketEventType.OPENED, opened.ticket(), Optional.of(owner), Optional.of(ownerName),
                        type.eventData(details));
            }
            return result;
        });
    }

    /**
     * Whether a ticket may be opened given who is on duty. True when the rule is off, or presence
     * cannot be trusted to say that nobody is: it has not settled, or could not be read.
     */
    public boolean mayOpenWithoutStaff() {
        return !this.settings.get().blockWithoutStaff() || !this.presence.knownUnstaffed();
    }

    public @NotNull CompletableFuture<CancelResult> cancel(@NotNull UUID owner, @NotNull String ownerName) {
        return this.tasks.supply("cancel a ticket", () -> {
            CancelResult result = this.transitions.cancel(owner);
            if (result instanceof CancelResult.Cancelled cancelled) {
                publish(TicketEventType.CANCELLED, cancelled.ticket(), Optional.of(owner), Optional.of(ownerName),
                        Map.of());
            }
            return result;
        });
    }

    public @NotNull CompletableFuture<StatusResult> status(@NotNull UUID player, boolean isStaff) {
        return this.tasks.supply("read a ticket's status", () -> {
            if (isStaff) {
                Optional<Ticket> leading = this.repository.ledBy(player);
                if (leading.isPresent()) {
                    return new StatusResult.StaffLeading(leading.get());
                }
            }
            List<Ticket> open = this.repository.openTicketsOf(player);
            if (open.isEmpty()) {
                return isStaff ? new StatusResult.StaffIdle() : new StatusResult.NoTicket();
            }
            Ticket ticket = this.repository.openHelpTicketOf(player).orElse(open.getFirst());
            if (ticket.stage() == TicketStage.WAITING) {
                return new StatusResult.Waiting(ticket, this.repository.position(ticket.id()));
            }
            if (ticket.stage() == TicketStage.IN_PROGRESS && ticket.lead().isPresent()) {
                return new StatusResult.InProgress(ticket, ticket.lead().get());
            }
            if (ticket.stage() == TicketStage.SUSPENDED) {
                return new StatusResult.Suspended(ticket);
            }
            Optional<HoldInfo> hold = ticket.stage() == TicketStage.ON_HOLD ? this.repository.holdOf(ticket.id())
                    : Optional.empty();
            if (hold.isPresent()) {
                long secondsLeft = Duration.between(this.clock.instant(), hold.get().deadline()).toSeconds();
                // Rounded up: never promise less time than there is.
                return new StatusResult.OnHold(ticket, hold.get().party(), Math.max(1, (secondsLeft + 59) / 60));
            }
            return new StatusResult.Other(ticket);
        });
    }

    public @NotNull CompletableFuture<StatsResult> stats() {
        return this.tasks.supply("read ticket statistics", () -> {
            Instant startOfToday = this.clock.instant().atZone(this.settings.get().zone()).toLocalDate()
                    .atStartOfDay(this.settings.get().zone()).toInstant();
            return new StatsResult(this.repository.countIn(TicketStage.WAITING),
                    this.repository.countIn(TicketStage.IN_PROGRESS) + this.repository.countIn(TicketStage.ON_HOLD),
                    this.repository.finishedSince(startOfToday), this.repository.finishedAllTime());
        });
    }

    /** One page of the queue. A page past the end gives the last page. */
    public @NotNull CompletableFuture<QueuePage> queue(int page, @NotNull Optional<String> category,
                                                       @NotNull Optional<String> type) {
        return this.tasks.supply("read the queue", () -> {
            int pageSize = this.settings.get().queuePageSize();
            int total = this.repository.queueCount(category, type);
            int pages = Math.max(1, (total + pageSize - 1) / pageSize);
            int shown = Math.clamp(page, 1, pages);
            List<Ticket> tickets = this.repository.queue((shown - 1) * pageSize, pageSize, category, type);
            // whereAll: an owner is shown as offline only when presence really says so.
            Map<UUID, Whereabouts> owners = this.presence.whereAll(tickets.stream().map(Ticket::owner).toList());
            List<QueueEntry> entries = new ArrayList<>();
            for (Ticket ticket : tickets) {
                entries.add(new QueueEntry(ticket, this.repository.position(ticket.id()), owners.get(ticket.owner())));
            }
            return new QueuePage(entries, shown, pages);
        });
    }

    /**
     * Claims the oldest waiting ticket this staff member can take: not their own, and with its
     * owner online. Among the tickets read so far, those whose owners are known to be online are
     * tried first. Those whose owners presence cannot answer for are tried after them, oldest first: before presence has settled an
     * owner it does not list may only not have been reported yet, and when it cannot be read
     * nothing is known about anyone. Only an owner who really is absent is passed over.
     *
     * <p>The queue is read a batch at a time. When presence answers for nobody in a batch, there is
     * no known owner to wait for: the tickets passed so far are tried straight away, oldest first,
     * and the next batch is read only if none of them could be taken. Otherwise a presence that
     * cannot be read would be asked about the whole queue before anything was claimed.
     */
    public @NotNull CompletableFuture<NextResult> next(@NotNull UUID staff, @NotNull String staffName,
                                                       @NotNull Optional<String> category) {
        return this.tasks.supply("take the next ticket", () -> {
            boolean sawWaiting = false;
            List<Long> ownerUnknown = new ArrayList<>();
            for (int offset = 0; ; offset += NEXT_BATCH) {
                List<Ticket> batch = this.repository.queue(offset, NEXT_BATCH, category, Optional.empty());
                if (batch.isEmpty()) {
                    break;
                }
                Map<UUID, Whereabouts> owners = this.presence.whereAll(batch.stream().map(Ticket::owner).toList());
                boolean answered = owners.values().stream().anyMatch(where -> !(where instanceof Whereabouts.Unknown));
                for (Ticket ticket : batch) {
                    if (ticket.stage() != TicketStage.WAITING) {
                        continue;
                    }
                    sawWaiting = true;
                    if (ticket.owner().equals(staff)) {
                        continue;
                    }
                    switch (owners.get(ticket.owner())) {
                        case Whereabouts.Absent ignored -> {
                            // Really offline: left for when they are back.
                        }
                        case Whereabouts.Unknown ignored -> ownerUnknown.add(ticket.id());
                        case Whereabouts.Present ignored -> {
                            Optional<NextResult> ended = claimForNext(ticket.id(), staff, staffName);
                            if (ended.isPresent()) {
                                return ended.get();
                            }
                        }
                    }
                }
                if (!answered) {
                    Optional<NextResult> ended = claimFirstForNext(ownerUnknown, staff, staffName);
                    if (ended.isPresent()) {
                        return ended.get();
                    }
                    ownerUnknown.clear();
                }
            }
            return claimFirstForNext(ownerUnknown, staff, staffName)
                    .orElse(sawWaiting ? new NextResult.NoneOnline() : new NextResult.NoneWaiting());
        });
    }

    /** @return how the search ends, or nothing when none of these tickets could be taken */
    private @NotNull Optional<NextResult> claimFirstForNext(@NotNull List<Long> ticketIds, @NotNull UUID staff,
                                                            @NotNull String staffName) {
        for (long ticketId : ticketIds) {
            Optional<NextResult> ended = claimForNext(ticketId, staff, staffName);
            if (ended.isPresent()) {
                return ended;
            }
        }
        return Optional.empty();
    }

    /** @return how the search ends, or nothing when the ticket after this one should be tried */
    private @NotNull Optional<NextResult> claimForNext(long ticketId, @NotNull UUID staff, @NotNull String staffName) {
        return switch (claimAndPublish(ticketId, staff, staffName)) {
            case ClaimResult.Claimed claimed -> Optional.of(new NextResult.Claimed(claimed.ticket()));
            // Someone else took it, or it left the queue.
            case ClaimResult.AlreadyClaimed ignored -> Optional.empty();
            case ClaimResult.NotWaiting ignored -> Optional.empty();
            case ClaimResult.OwnTicket ignored -> Optional.empty();
            case ClaimResult.AlreadyLeading refused -> Optional.of(new NextResult.Refused(refused));
            case ClaimResult.OwnTicketHandled refused -> Optional.of(new NextResult.Refused(refused));
        };
    }

    /** Claims the waiting ticket of the player with this name. */
    public @NotNull CompletableFuture<SelectResult> select(@NotNull UUID staff, @NotNull String staffName,
                                                           @NotNull String ownerName) {
        return this.tasks.watch("select a ticket", this.names.uuidOf(ownerName).thenApplyAsync(resolved -> {
            if (resolved.isEmpty()) {
                return (SelectResult) new SelectResult.UnknownPlayer(ownerName);
            }
            UUID owner = resolved.get();
            Optional<Ticket> waiting = this.repository.openTicketsOf(owner).stream()
                    .filter(ticket -> ticket.stage() == TicketStage.WAITING).findFirst();
            if (waiting.isEmpty()) {
                return new SelectResult.NotWaiting(owner);
            }
            ClaimResult result = claimAndPublish(waiting.get().id(), staff, staffName);
            if (result instanceof ClaimResult.Claimed claimed) {
                return new SelectResult.Claimed(claimed.ticket());
            }
            return new SelectResult.Refused(owner, result);
        }, this.dbExecutor));
    }

    public @NotNull CompletableFuture<ClaimResult> claim(long ticketId, @NotNull UUID staff,
                                                         @NotNull String staffName) {
        return this.tasks.supply("claim a ticket", () -> claimAndPublish(ticketId, staff, staffName));
    }

    private @NotNull ClaimResult claimAndPublish(long ticketId, @NotNull UUID staff, @NotNull String staffName) {
        ClaimResult result = this.transitions.claim(ticketId, staff);
        if (result instanceof ClaimResult.Claimed claimed) {
            publish(TicketEventType.CLAIMED, claimed.ticket(), Optional.of(staff), Optional.of(staffName), Map.of());
            // Their own waiting ticket was suspended for them. No actor: nobody chose it, so they are told.
            claimed.suspendedOwn().ifPresent(own -> publish(TicketEventType.SUSPENDED, own, Optional.empty(),
                    Optional.empty(), Map.of()));
        }
        return result;
    }

    /** The ticket this staff member is leading right now. */
    public @NotNull CompletableFuture<Optional<Ticket>> current(@NotNull UUID staff) {
        return this.tasks.supply("read the current ticket", () -> this.repository.ledBy(staff));
    }

    public @NotNull CompletableFuture<Optional<Ticket>> ticket(long ticketId) {
        return this.tasks.supply("read a ticket", () -> this.repository.byId(ticketId));
    }

    /** The player's ticket that is waiting to be claimed, if they have one. */
    public @NotNull CompletableFuture<Optional<Ticket>> waitingTicketOf(@NotNull UUID owner) {
        return this.tasks.supply("read a player's waiting ticket", () -> this.repository.openTicketsOf(owner).stream()
                .filter(ticket -> ticket.stage() == TicketStage.WAITING).findFirst());
    }

    /**
     * The helpers on the ticket a staff member leads, read just before it is finished. Finishing
     * releases them, and they need telling wherever they are.
     */
    private @NotNull List<UUID> helpersOfLed(@NotNull UUID lead) {
        return this.repository.ledBy(lead).map(ticket -> this.repository.helpersOf(ticket.id())).orElse(List.of());
    }

    public @NotNull CompletableFuture<FinishResult> drop(@NotNull UUID lead, @NotNull String leadName) {
        return this.tasks.supply("drop a ticket", () -> {
            List<UUID> helpers = helpersOfLed(lead);
            FinishResult result = this.transitions.drop(lead);
            if (result instanceof FinishResult.Finished finished) {
                publish(TicketEventType.DROPPED, finished.ticket(), Optional.of(lead), Optional.of(leadName),
                        Map.of(TicketEventMessage.RELEASED, TicketEventMessage.joined(helpers)));
            }
            return result;
        });
    }

    public @NotNull CompletableFuture<FinishResult> close(@NotNull UUID lead, @NotNull String leadName) {
        return this.tasks.supply("close a ticket", () -> {
            List<UUID> helpers = helpersOfLed(lead);
            FinishResult result = this.transitions.close(lead);
            if (result instanceof FinishResult.Finished finished) {
                publish(TicketEventType.CLOSED, finished.ticket(), Optional.of(lead), Optional.of(leadName),
                        Map.of(TicketEventMessage.CREDITED, joined(finished.credits()),
                                TicketEventMessage.RELEASED, TicketEventMessage.joined(helpers)));
                publishPointsEarned(finished.ticket(), finished.credits());
            }
            return result;
        });
    }

    /**
     * @param staff     who rejected it; empty for the console
     * @param actorName the name shown for whoever rejected it
     */
    public @NotNull CompletableFuture<RejectResult> reject(long ticketId, @NotNull Optional<UUID> staff,
                                                           @NotNull String actorName, @NotNull String reason) {
        return this.tasks.supply("reject a ticket", () -> {
            RejectResult result = this.transitions.reject(ticketId, staff.orElse(null), reason);
            if (result instanceof RejectResult.Rejected rejected) {
                publish(TicketEventType.REJECTED, rejected.ticket(), staff, Optional.of(actorName),
                        Map.of(TicketEventMessage.REASON, reason,
                                TicketEventMessage.CREDITED, joined(rejected.credits())));
                publishPointsEarned(rejected.ticket(), rejected.credits());
            }
            return result;
        });
    }

    /** Suspends the owner's waiting help ticket by hand. */
    public @NotNull CompletableFuture<SuspendResult> suspend(@NotNull UUID owner, @NotNull String ownerName) {
        return this.tasks.supply("suspend a ticket", () -> {
            SuspendResult result = this.transitions.suspendOwn(owner);
            if (result instanceof SuspendResult.Suspended suspended) {
                publish(TicketEventType.SUSPENDED, suspended.ticket(), Optional.of(owner), Optional.of(ownerName),
                        Map.of());
            }
            return result;
        });
    }

    /** Puts the owner's suspended help ticket back in the queue by hand. */
    public @NotNull CompletableFuture<ResumeResult> resume(@NotNull UUID owner, @NotNull String ownerName) {
        return this.tasks.supply("resume a ticket", () -> {
            ResumeResult result = this.transitions.resumeOwn(owner);
            if (result instanceof ResumeResult.Resumed resumed) {
                publish(TicketEventType.UNSUSPENDED, resumed.ticket(), Optional.of(owner), Optional.of(ownerName),
                        Map.of(TicketEventMessage.POSITION, String.valueOf(resumed.position())));
            }
            return result;
        });
    }

    /**
     * Removes every open ticket a player has, at whatever stage.
     *
     * @param by     who removed them; empty for the console
     * @param byName the name shown for whoever removed them
     */
    public @NotNull CompletableFuture<List<RemovedTicket>> remove(@NotNull UUID player, @NotNull Optional<UUID> by,
                                                                  @NotNull String byName) {
        return this.tasks.supply("remove a player's tickets", () -> {
            List<RemovedTicket> removed = this.transitions.remove(player, by.orElse(null));
            for (RemovedTicket ticket : removed) {
                publish(TicketEventType.REMOVED, ticket.ticket(), by, Optional.of(byName),
                        Map.of(TicketEventMessage.RELEASED, TicketEventMessage.joined(ticket.released())));
            }
            return removed;
        });
    }

    public @NotNull CompletableFuture<Integer> waitingCount() {
        return this.tasks.supply("count waiting tickets", () -> this.repository.countIn(TicketStage.WAITING));
    }

    private static @NotNull String joined(@NotNull Credits credits) {
        return TicketEventMessage.joined(credits.staff());
    }

    /** One event per staff member who earned points, so each is told on whichever server they are on. */
    private void publishPointsEarned(@NotNull Ticket ticket, @NotNull Credits credits) {
        credits.balances().forEach((staff, balance) -> publish(TicketEventType.POINTS_EARNED, ticket,
                Optional.of(staff), Optional.empty(), Map.of(TicketEventMessage.STAFF, staff.toString(),
                        TicketEventMessage.POINTS, String.valueOf(credits.pointsEach()),
                        TicketEventMessage.BALANCE, String.valueOf(balance))));
    }

    private void publish(@NotNull TicketEventType type, @NotNull Ticket ticket, @NotNull Optional<UUID> actor,
                         @NotNull Optional<String> actorName, @NotNull Map<String, String> data) {
        this.bus.publish(new TicketEventMessage(type, this.serverId, ticket, actor, actorName,
                this.repository.countIn(TicketStage.WAITING), data));
    }
}
