package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.OneAtATime;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.network.AwayTracker;
import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import com.minecraftcitiesnetwork.tickers.network.EventBus;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.network.TicketEventMessage;
import com.minecraftcitiesnetwork.tickers.network.TicketEventType;
import com.minecraftcitiesnetwork.tickers.storage.DutyStore;
import com.minecraftcitiesnetwork.tickers.storage.SweepStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.ticket.RequeueResult;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * The things that happen to tickets because time passed, not because someone ran a command:
 * holds when an owner or lead leaves the network, reminders, resuming, requeueing, the end of
 * time off duty, and putting automatically suspended tickets back in the queue.
 *
 * <p>Every server runs one. Each change is conditional, and the event is published only by the
 * server whose change won, so it does not matter how many run at once or which is first.
 *
 * <p>A sweep blocks: queue it on the database executor with {@link #sweepOn(Executor)}.
 */
public final class NetworkSweeper {

    private final TicketTransitions transitions;
    private final SweepStore store;
    private final DutyStore duty;
    private final Presence presence;
    private final AwayTracker away;
    private final EventBus bus;
    private final AtomicReference<TicketSettings> settings;
    private final String serverId;
    private final Clock clock;
    private final Logger logger;
    /** So a database or Redis outage is reported once, not on every sweep. */
    private volatile boolean failing;
    private final OneAtATime sweeps = new OneAtATime();

    public NetworkSweeper(@NotNull TicketTransitions transitions, @NotNull SweepStore store, @NotNull DutyStore duty,
                          @NotNull Presence presence, @NotNull AwayTracker away, @NotNull EventBus bus,
                          @NotNull AtomicReference<TicketSettings> settings, @NotNull String serverId,
                          @NotNull Clock clock, @NotNull Logger logger) {
        this.transitions = transitions;
        this.store = store;
        this.duty = duty;
        this.presence = presence;
        this.away = away;
        this.bus = bus;
        this.settings = settings;
        this.serverId = serverId;
        this.clock = clock;
        this.logger = logger;
    }

    /** Queues a sweep, unless the last one queued has not finished: see {@link OneAtATime}. */
    public void sweepOn(@NotNull Executor executor) {
        this.sweeps.runOn(executor, this::sweep);
    }

    /** One sweep. Blocks on the database and Redis. */
    void sweep() {
        try {
            Instant now = this.clock.instant().truncatedTo(ChronoUnit.SECONDS);
            endExpiredDuty(now);
            unsuspend();
            sweepHandled(now);
            if (this.failing) {
                this.failing = false;
                this.logger.info("The ticket sweep is working again.");
            }
        } catch (RuntimeException ex) {
            if (!this.failing) {
                this.failing = true;
                this.logger.log(Level.WARNING, "The ticket sweep failed. Holds and reminders wait until it works"
                        + " again; it is retried every few seconds.", ex);
            }
        }
    }

    private void endExpiredDuty(@NotNull Instant now) {
        for (UUID staff : this.duty.expired(now)) {
            if (this.duty.endIfExpired(staff, now)) {
                this.bus.publishDuty(new DutyMessage(this.serverId, staff, Optional.empty(),
                        DutyMessage.Cause.EXPIRED));
            }
        }
    }

    private void unsuspend() {
        for (long ticketId : this.transitions.resumableAutomatically()) {
            this.transitions.unsuspendAutomatically(ticketId).ifPresent(resumed -> publish(
                    TicketEventType.UNSUSPENDED, resumed.ticket(),
                    Map.of(TicketEventMessage.POSITION, String.valueOf(resumed.position()))));
        }
    }

    private void sweepHandled(@NotNull Instant now) {
        // Without Redis, or just after it comes back, nobody has an entry, which would put every
        // ticket on hold. A read that fails says so itself, below.
        if (!this.presence.settled()) {
            return;
        }
        List<HandledTicket> handled = this.store.handled();
        if (handled.isEmpty()) {
            return;
        }
        Set<UUID> parties = new HashSet<>();
        for (HandledTicket ticket : handled) {
            parties.add(ticket.ticket().owner());
            ticket.ticket().lead().ifPresent(parties::add);
        }
        Optional<Map<UUID, PresenceEntry>> read = this.presence.read(parties);
        if (read.isEmpty()) {
            // Not read, so nobody is known to be away: no absence is counted from this sweep.
            return;
        }
        Set<UUID> present = read.get().keySet();
        Map<UUID, Instant> awaySince = new HashMap<>();
        for (UUID party : parties) {
            if (present.contains(party)) {
                this.away.clear(party);
            } else {
                awaySince.put(party, this.away.awaySince(party, now));
            }
        }
        // Checked again: had Redis dropped while presence was being read, "absent" would mean nothing.
        if (!this.presence.settled()) {
            return;
        }
        Map<Long, HandledTicket> byId = new HashMap<>();
        handled.forEach(ticket -> byId.put(ticket.ticket().id(), ticket));
        TicketSettings current = this.settings.get();
        for (SweepAction action : SweepPlanner.plan(new SweepInput(handled, present, awaySince, now), current)) {
            apply(action, byId, now, current);
        }
    }

    private void apply(@NotNull SweepAction action, @NotNull Map<Long, HandledTicket> handled, @NotNull Instant now,
                       @NotNull TicketSettings current) {
        switch (action) {
            case SweepAction.Hold hold -> this.transitions.hold(hold.ticketId(), hold.party(), hold.deadline())
                    .ifPresent(ticket -> publish(TicketEventType.HELD, ticket, Map.of(
                            TicketEventMessage.PARTY, hold.party().name(),
                            TicketEventMessage.DEADLINE, hold.deadline().toString())));
            case SweepAction.Resume resume -> this.transitions.resumeFromHold(resume.ticketId())
                    .ifPresent(ticket -> publish(TicketEventType.RESUMED, ticket, Map.of()));
            case SweepAction.Requeue requeue -> this.transitions.requeue(requeue.ticketId())
                    .ifPresent(this::publishRequeued);
            case SweepAction.HoldNotice notice -> {
                HandledTicket ticket = handled.get(notice.ticketId());
                Instant notAfter = now.minusSeconds(current.hold().noticeSeconds());
                if (ticket != null && ticket.hold().isPresent()
                        && this.store.claimNotice(notice.ticketId(), now, notAfter)) {
                    publish(TicketEventType.HELD_REMINDER, ticket.ticket(), Map.of(
                            TicketEventMessage.PARTY, ticket.hold().get().party().name(),
                            TicketEventMessage.DEADLINE, ticket.hold().get().deadline().toString()));
                }
            }
        }
    }

    private void publishRequeued(@NotNull RequeueResult requeued) {
        publish(TicketEventType.REQUEUED, requeued.ticket(), Map.of(
                TicketEventMessage.POSITION, String.valueOf(requeued.position()),
                TicketEventMessage.RELEASED, TicketEventMessage.joined(requeued.released())));
    }

    private void publish(@NotNull TicketEventType type, @NotNull Ticket ticket, @NotNull Map<String, String> data) {
        this.bus.publish(new TicketEventMessage(type, this.serverId, ticket, Optional.empty(), Optional.empty(),
                this.store.waitingCount(), data));
    }
}
