package com.minecraftcitiesnetwork.tickers.collab;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import com.minecraftcitiesnetwork.tickers.network.EventBus;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.network.Whereabouts;
import com.minecraftcitiesnetwork.tickers.network.TicketEventMessage;
import com.minecraftcitiesnetwork.tickers.network.TicketEventType;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.ticket.JoinResult;
import com.minecraftcitiesnetwork.tickers.ticket.TransferResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Staff working on tickets together: handing one over, joining one as a helper, and escalating
 * one to the next tier. Like the ticket service, each method runs on the database executor and
 * publishes an event only when its change won.
 *
 * <p>A returned future fails only for a broken database or similar; the cause is already logged.
 */
public final class CollaborationService {

    private final TicketTransitions transitions;
    private final TicketRepository repository;
    private final Presence presence;
    private final EventBus bus;
    private final Predicate<UUID> onDuty;
    private final AtomicReference<TierSettings> tiers;
    private final String serverId;
    private final LoggedTasks tasks;

    /** @param onDuty whether a staff member is taking tickets */
    public CollaborationService(@NotNull TicketTransitions transitions, @NotNull TicketRepository repository,
                                @NotNull Presence presence, @NotNull EventBus bus, @NotNull Predicate<UUID> onDuty,
                                @NotNull AtomicReference<TierSettings> tiers, @NotNull String serverId,
                                @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.transitions = transitions;
        this.repository = repository;
        this.presence = presence;
        this.bus = bus;
        this.onDuty = onDuty;
        this.tiers = tiers;
        this.serverId = serverId;
        this.tasks = new LoggedTasks(dbExecutor, logger);
    }

    /** Hands the ticket the lead is leading to another staff member, who must be online and on duty. */
    public @NotNull CompletableFuture<TransferResult> transfer(@NotNull UUID lead, @NotNull String leadName,
                                                               @NotNull UUID to) {
        return this.tasks.supply("transfer a ticket", () -> {
            Optional<TransferResult> refusal = whyNotAvailable(to);
            if (refusal.isPresent()) {
                return refusal.get();
            }
            TransferResult result = this.transitions.transfer(lead, to);
            if (result instanceof TransferResult.Transferred transferred) {
                publishHandover(TicketEventType.TRANSFERRED, transferred, leadName, Map.of());
            }
            return result;
        });
    }

    /**
     * Whether the target can be handed a ticket at all, from presence and duty. Presence is the
     * only thing that says someone on another server is staff, so without an entry for them the
     * ticket is not handed over. An entry that is there is believed even before presence has
     * settled; only a missing one may mean "not reported yet" and not "offline".
     */
    private @NotNull Optional<TransferResult> whyNotAvailable(@NotNull UUID target) {
        return switch (this.presence.where(target)) {
            case Whereabouts.Unknown ignored -> Optional.of(new TransferResult.Unavailable());
            case Whereabouts.Absent ignored -> Optional.of(new TransferResult.TargetOffline());
            case Whereabouts.Present present when !present.entry().staff() -> Optional.of(new TransferResult.NotStaff());
            case Whereabouts.Present ignored -> this.onDuty.test(target) ? Optional.empty()
                    : Optional.of(new TransferResult.TargetOffDuty());
        };
    }

    private void publishHandover(@NotNull TicketEventType type, @NotNull TransferResult.Transferred transferred,
                                 @NotNull String leadName, @NotNull Map<String, String> extra) {
        Map<String, String> data = new HashMap<>(extra);
        data.put(TicketEventMessage.FROM, transferred.from().toString());
        data.put(TicketEventMessage.TO, transferred.to().toString());
        publish(type, transferred.ticket(), Optional.of(transferred.from()), Optional.of(leadName), data);
        announceSuspended(transferred.suspendedOwn());
    }

    /** Their own waiting ticket was suspended for them. No actor: nobody chose it, so they are told. */
    private void announceSuspended(@NotNull Optional<Ticket> suspended) {
        suspended.ifPresent(own -> publish(TicketEventType.SUSPENDED, own, Optional.empty(), Optional.empty(),
                Map.of()));
    }

    /**
     * Joins the ticket of this owner that someone is handling, as a helper.
     *
     * @param mayJoinAny whether the helper may join without being a mentor of the ticket's lead
     */
    public @NotNull CompletableFuture<JoinResult> join(@NotNull UUID helper, @NotNull String helperName,
                                                       @NotNull UUID owner, boolean mayJoinAny) {
        return this.tasks.supply("join a ticket", () -> {
            Optional<Ticket> handled = this.repository.openTicketsOf(owner).stream()
                    .filter(ticket -> ticket.stage() == TicketStage.IN_PROGRESS
                            || ticket.stage() == TicketStage.ON_HOLD).findFirst();
            if (handled.isEmpty()) {
                return new JoinResult.NoActiveTicket();
            }
            JoinResult result = this.transitions.joinAsHelper(handled.get().id(), helper, mayJoinAny);
            if (result instanceof JoinResult.Joined joined) {
                publish(TicketEventType.HELPER_JOINED, joined.ticket(), Optional.of(helper), Optional.of(helperName),
                        Map.of(TicketEventMessage.HELPER, helper.toString()));
                announceSuspended(joined.suspendedOwn());
            }
            return result;
        });
    }

    /** Stops helping. Empty when they are helping on nothing. */
    public @NotNull CompletableFuture<Optional<Ticket>> leave(@NotNull UUID helper, @NotNull String helperName) {
        return this.tasks.supply("leave a ticket", () -> {
            Optional<Ticket> left = this.transitions.leave(helper);
            left.ifPresent(ticket -> publish(TicketEventType.HELPER_LEFT, ticket, Optional.of(helper),
                    Optional.of(helperName), Map.of(TicketEventMessage.HELPER, helper.toString())));
            return left;
        });
    }

    /** The ticket this staff member is working on: the one they lead, or else the one they have helped on longest. */
    public @NotNull CompletableFuture<Optional<Ticket>> handling(@NotNull UUID staff) {
        return this.tasks.supply("read the ticket being handled", () -> this.repository.ledBy(staff)
                .or(() -> this.repository.helpingOn(staff).stream().findFirst()));
    }

    /** Whether this staff member leads or helps on this ticket right now. */
    public @NotNull CompletableFuture<Boolean> isHandling(@NotNull UUID staff, long ticketId) {
        return this.tasks.supply("read whether a ticket is still being handled", () -> this.repository.ledBy(staff)
                .filter(led -> led.id() == ticketId).isPresent()
                || this.repository.helpingOn(staff).stream().anyMatch(helped -> helped.id() == ticketId));
    }

    /** The helpers on the ticket this staff member leads; none when they lead nothing. */
    public @NotNull CompletableFuture<List<UUID>> helpersOfLed(@NotNull UUID lead) {
        return this.tasks.supply("read a ticket's helpers", () -> this.repository.ledBy(lead)
                .map(ticket -> this.repository.helpersOf(ticket.id())).orElse(List.of()));
    }

    public @NotNull CompletableFuture<List<UUID>> helpersOf(long ticketId) {
        return this.tasks.supply("read a ticket's helpers", () -> this.repository.helpersOf(ticketId));
    }

    /**
     * Who the lead could escalate their ticket to: staff of the next tier up who are free. When
     * there are none, the request still goes out as an event, so staff of that tier who are
     * offline can be told through the notification system.
     *
     * @param leadTier the lead's own tier; empty when they have none
     */
    public @NotNull CompletableFuture<EscalationOptions> escalationOptions(@NotNull UUID lead,
                                                                           @NotNull String leadName,
                                                                           @NotNull Optional<String> leadTier) {
        return this.tasks.supply("find who a ticket can be escalated to", () -> {
            EscalationOptions options = options(lead, leadTier);
            if (options instanceof EscalationOptions.Available available && available.candidates().isEmpty()) {
                publish(TicketEventType.ESCALATION_UNAVAILABLE, available.ticket(), Optional.of(lead),
                        Optional.of(leadName), Map.of(TicketEventMessage.TIER, available.tier().id()));
            }
            return options;
        });
    }

    private @NotNull EscalationOptions options(@NotNull UUID lead, @NotNull Optional<String> leadTier) {
        Optional<Ticket> led = this.repository.ledBy(lead);
        if (led.isEmpty()) {
            return new EscalationOptions.NotLeading();
        }
        Optional<Tier> tier = this.tiers.get().above(leadTier);
        if (tier.isEmpty()) {
            return new EscalationOptions.NoHigherTier();
        }
        boolean everyoneReported = this.presence.settled();
        Optional<Map<UUID, PresenceEntry>> everyone = this.presence.readAll();
        if (everyone.isEmpty()) {
            // Not read, nobody is known to be unavailable.
            return new EscalationOptions.Unavailable();
        }
        List<EscalationCandidate> candidates = new ArrayList<>();
        for (Map.Entry<UUID, PresenceEntry> present : everyone.get().entrySet()) {
            UUID staff = present.getKey();
            PresenceEntry entry = present.getValue();
            if (entry.staff() && entry.tier().filter(tier.get().id()::equals).isPresent()
                    && isFree(staff, led.get())) {
                candidates.add(new EscalationCandidate(staff, entry.server()));
            }
        }
        // Not settled, the list is short of everyone not yet reported. Those on it are real, but an
        // empty one would be a guess.
        if (candidates.isEmpty() && !everyoneReported) {
            return new EscalationOptions.Unavailable();
        }
        candidates.sort(Comparator.comparing(EscalationCandidate::staff));
        return new EscalationOptions.Available(led.get(), tier.get(), candidates);
    }

    /** On duty, not the ticket's owner or lead, not leading anything, and with no ticket of their own being handled. */
    private boolean isFree(@NotNull UUID staff, @NotNull Ticket ticket) {
        if (!this.onDuty.test(staff) || staff.equals(ticket.owner())
                || ticket.lead().filter(staff::equals).isPresent() || this.repository.ledBy(staff).isPresent()) {
            return false;
        }
        return this.repository.openHelpTicketOf(staff)
                .map(own -> own.stage() != TicketStage.IN_PROGRESS && own.stage() != TicketStage.ON_HOLD)
                .orElse(true);
    }

    /** Hands the lead's ticket up to one of the candidates {@link #escalationOptions} listed. */
    public @NotNull CompletableFuture<EscalateResult> escalate(@NotNull UUID lead, @NotNull String leadName,
                                                               @NotNull Optional<String> leadTier,
                                                               @NotNull UUID to) {
        return this.tasks.supply("escalate a ticket", () -> {
            // Worked out again: the dialog may have been open a while, and people come and go.
            if (!(options(lead, leadTier) instanceof EscalationOptions.Available available)
                    || available.candidates().stream().noneMatch(candidate -> candidate.staff().equals(to))) {
                return new EscalateResult.NotAvailable();
            }
            TransferResult result = this.transitions.transfer(lead, to);
            if (result instanceof TransferResult.Transferred transferred) {
                publishHandover(TicketEventType.ESCALATED, transferred, leadName,
                        Map.of(TicketEventMessage.TIER, available.tier().id()));
                return new EscalateResult.Escalated(transferred.ticket(), to, available.tier());
            }
            return new EscalateResult.Refused(result);
        });
    }

    private void publish(@NotNull TicketEventType type, @NotNull Ticket ticket, @NotNull Optional<UUID> actor,
                         @NotNull Optional<String> actorName, @NotNull Map<String, String> data) {
        this.bus.publish(new TicketEventMessage(type, this.serverId, ticket, actor, actorName,
                this.repository.countIn(TicketStage.WAITING), data));
    }
}
