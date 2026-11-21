package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketOutcome;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.ticket.CancelResult;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.CreditPolicy;
import com.minecraftcitiesnetwork.tickers.ticket.Credits;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.RejectResult;
import com.minecraftcitiesnetwork.tickers.type.HelpType;
import com.minecraftcitiesnetwork.tickers.type.TicketType;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.ibatis.exceptions.PersistenceException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The only code that changes a ticket's stage. Each change is one transaction built around a
 * conditional update of {@code Ticket.stage}: the row count says whether this call won, so two
 * servers can never both succeed. The same transaction keeps the stage's own tables in step.
 *
 * <p>Every method blocks: call it from the database executor.
 */
public final class TicketTransitions {

    private static final String LIMIT_INDEX = "idx_ticket_active_limit";
    private static final String LEAD_STAFF_INDEX = "idx_ticket_handler_active_lead_staff";
    private static final String ROLE_LEAD = "LEAD";

    /** Stages in which someone is handling a ticket, so its owner may not take on others. */
    private static final Set<String> BEING_HANDLED = Set.of(TicketStage.IN_PROGRESS.name(),
            TicketStage.ON_HOLD.name());

    private static final String KIND_RESOLVED = "RESOLVED";
    private static final String KIND_REJECTED = "REJECTED";

    private final MariaDatabase database;
    private final Clock clock;
    private final AtomicReference<TicketSettings> settings;
    private final PointsLedger ledger;

    public TicketTransitions(@NotNull MariaDatabase database, @NotNull Clock clock,
                             @NotNull AtomicReference<TicketSettings> settings,
                             @NotNull AtomicReference<ShopSettings> shop) {
        this.database = database;
        this.clock = clock;
        this.settings = settings;
        this.ledger = new PointsLedger(shop);
    }

    /**
     * Opens a ticket: the limit and cooldown checks, the ticket with its limit key, the type's
     * details and the new cooldown, all in one transaction.
     */
    public <D> @NotNull OpenResult open(@NotNull TicketType<D> type, @NotNull D details, @NotNull UUID owner,
                                        @NotNull String category, @NotNull String description,
                                        @NotNull String originServer, long cooldownSeconds) {
        Instant now = now();
        Optional<String> limitKey = type.limitKey(owner, details);
        try (SqlSessionWrapper session = this.database.openSession()) {
            // Checked before the cooldown: a player who already has a ticket should hear about that
            // ticket, not be told to wait. The unique index below still decides a race.
            if (limitKey.isPresent()) {
                Optional<TicketEntity> holder = session.ticketMapper().selectOpenByLimitKey(limitKey.get());
                if (holder.isPresent()) {
                    return new OpenResult.AlreadyOpen(type.alreadyOpenKey(),
                            Optional.of(TicketRepository.toTicket(session, holder.get())));
                }
            }
            Optional<Instant> expiry = session.cooldownMapper().selectExpiry(owner, type.id());
            if (expiry.isPresent() && expiry.get().isAfter(now)) {
                return new OpenResult.OnCooldown(Duration.between(now, expiry.get()).toSeconds());
            }
            IdHolder holder = new IdHolder();
            session.ticketMapper().insert(new TicketEntity(0, type.id(), category, owner, description, originServer,
                    now, limitKey.orElse(null), TicketStage.WAITING.name()), holder);
            type.insertDetails(session, holder.id, details);
            if (cooldownSeconds > 0) {
                session.cooldownMapper().upsert(owner, type.id(), now.plusSeconds(cooldownSeconds));
            }
            session.session().commit();
            Ticket ticket = TicketRepository.toTicket(session, session.ticketMapper().selectById(holder.id).orElseThrow());
            return new OpenResult.Opened(ticket, session.ticketMapper().positionOf(holder.id));
        } catch (PersistenceException ex) {
            if (!isDuplicate(ex, LIMIT_INDEX) || limitKey.isEmpty()) {
                throw ex;
            }
        }
        // The session above closed without a commit, which rolled the insert back.
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            Optional<Ticket> existing = session.ticketMapper().selectOpenByLimitKey(limitKey.get())
                    .map(entity -> TicketRepository.toTicket(session, entity));
            return new OpenResult.AlreadyOpen(type.alreadyOpenKey(), existing);
        }
    }

    /** Claims a waiting ticket for a staff member, who becomes its lead. */
    public @NotNull ClaimResult claim(long ticketId, @NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            Optional<TicketEntity> own = session.ticketMapper().selectOpenByOwnerAndType(staff, HelpType.ID);
            if (own.isPresent() && BEING_HANDLED.contains(own.get().stage())) {
                return new ClaimResult.OwnTicketHandled();
            }
            if (session.ticketMapper().claim(ticketId, staff) == 0) {
                return whyNotClaimed(session, ticketId, staff);
            }
            session.ticketHandlerMapper().insert(ticketId, staff, ROLE_LEAD, now());
            session.session().commit();
            return new ClaimResult.Claimed(
                    TicketRepository.toTicket(session, session.ticketMapper().selectById(ticketId).orElseThrow()));
        } catch (PersistenceException ex) {
            if (isDuplicate(ex, LEAD_STAFF_INDEX)) {
                // Closing without a commit undid the stage change: the ticket is waiting again.
                return new ClaimResult.AlreadyLeading();
            }
            throw ex;
        }
    }

    private static @NotNull ClaimResult whyNotClaimed(@NotNull SqlSessionWrapper session, long ticketId,
                                                      @NotNull UUID staff) {
        Optional<TicketEntity> current = session.ticketMapper().selectById(ticketId);
        if (current.isEmpty()) {
            return new ClaimResult.NotWaiting(TicketStage.FINISHED);
        }
        TicketStage stage = TicketStage.valueOf(current.get().stage());
        if (stage == TicketStage.WAITING && current.get().ownerUuid().equals(staff)) {
            return new ClaimResult.OwnTicket();
        }
        if (stage == TicketStage.IN_PROGRESS || stage == TicketStage.ON_HOLD) {
            return new ClaimResult.AlreadyClaimed();
        }
        return new ClaimResult.NotWaiting(stage);
    }

    /**
     * Cancels the owner's ticket while nobody has claimed it: their help ticket if they have one,
     * otherwise their oldest open ticket.
     */
    public @NotNull CancelResult cancel(@NotNull UUID owner) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            List<TicketEntity> open = session.ticketMapper().selectOpenByOwner(owner);
            if (open.isEmpty()) {
                return new CancelResult.NoTicket();
            }
            TicketEntity target = open.stream().filter(ticket -> ticket.type().equals(HelpType.ID)).findFirst()
                    .orElse(open.getFirst());
            if (!finish(session, target.id(), List.of(TicketStage.WAITING, TicketStage.SUSPENDED),
                    TicketOutcome.CANCELLED, owner, null)) {
                return new CancelResult.NotCancellable(currentStage(session, target.id()));
            }
            session.session().commit();
            return new CancelResult.Cancelled(reload(session, target.id()));
        }
    }

    /**
     * Rejects a waiting ticket with a reason.
     *
     * @param staff who rejected it; null for the console
     */
    public @NotNull RejectResult reject(long ticketId, @Nullable UUID staff, @NotNull String reason) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            if (!finish(session, ticketId, List.of(TicketStage.WAITING), TicketOutcome.REJECTED, staff, reason)) {
                return new RejectResult.NotWaiting(currentStage(session, ticketId));
            }
            Credits credits = Credits.none();
            if (staff != null) {
                // Rejecting with a reason is staff work too, so it is credited and earns points.
                Instant now = now();
                session.ticketCreditMapper().insert(ticketId, staff, CreditPolicy.ROLE_REJECTER, KIND_REJECTED, now);
                long points = this.ledger.pointsForRejecting();
                credits = new Credits(List.of(staff), points, this.ledger.earn(session, List.of(staff),
                        PointsLedger.EARN_REJECT, points, ticketId, now));
            }
            session.session().commit();
            return new RejectResult.Rejected(reload(session, ticketId), credits);
        }
    }

    /** Drops the ticket the staff member is leading, without resolving it. */
    public @NotNull FinishResult drop(@NotNull UUID lead) {
        return finishLed(lead, List.of(TicketStage.IN_PROGRESS, TicketStage.ON_HOLD), TicketOutcome.DROPPED);
    }

    /**
     * Closes the ticket the staff member is leading as resolved, credits everyone the credit mode
     * names, and pays their points. The owner is not asked to rate anything.
     */
    public @NotNull FinishResult close(@NotNull UUID lead) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            Optional<Long> led = session.ticketHandlerMapper().selectActiveLeadTicket(lead);
            if (led.isEmpty()) {
                return new FinishResult.NotLeading();
            }
            long ticketId = led.get();
            // Read before finishing: finishing ends the handler rows, but they stay readable.
            List<CreditPolicy.HandlerRow> handlers = session.ticketHandlerMapper().selectAllOf(ticketId).stream()
                    .map(row -> new CreditPolicy.HandlerRow(row.staffUuid(), row.role())).toList();
            if (!finish(session, ticketId, List.of(TicketStage.IN_PROGRESS), TicketOutcome.RESOLVED, lead, null)) {
                return new FinishResult.NotInExpectedStage(currentStage(session, ticketId));
            }
            Instant now = now();
            List<CreditPolicy.Credit> credited = CreditPolicy.resolved(handlers, lead, this.settings.get().creditMode());
            for (CreditPolicy.Credit credit : credited) {
                session.ticketCreditMapper().insert(ticketId, credit.staff(), credit.role(), KIND_RESOLVED, now);
            }
            List<UUID> staff = credited.stream().map(CreditPolicy.Credit::staff).toList();
            long points = this.ledger.pointsForResolving();
            Credits credits = new Credits(staff, points,
                    this.ledger.earn(session, staff, PointsLedger.EARN_RESOLVE, points, ticketId, now));
            session.session().commit();
            return new FinishResult.Finished(reload(session, ticketId), credits);
        }
    }

    private @NotNull FinishResult finishLed(@NotNull UUID lead, @NotNull List<TicketStage> expected,
                                            @NotNull TicketOutcome outcome) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            Optional<Long> ticketId = session.ticketHandlerMapper().selectActiveLeadTicket(lead);
            if (ticketId.isEmpty()) {
                return new FinishResult.NotLeading();
            }
            if (!finish(session, ticketId.get(), expected, outcome, lead, null)) {
                return new FinishResult.NotInExpectedStage(currentStage(session, ticketId.get()));
            }
            session.session().commit();
            return new FinishResult.Finished(reload(session, ticketId.get()), Credits.none());
        }
    }

    /**
     * The single finishing path: the conditional stage change, the resolution row, and the end
     * of every handler row, in the caller's transaction.
     *
     * @return whether the ticket was in an expected stage, and so is now finished
     */
    boolean finish(@NotNull SqlSessionWrapper session, long ticketId, @NotNull List<TicketStage> expected,
                   @NotNull TicketOutcome outcome, @Nullable UUID actor, @Nullable String reason) {
        List<String> expectedNames = expected.stream().map(TicketStage::name).toList();
        if (session.ticketMapper().updateStage(ticketId, expectedNames, TicketStage.FINISHED.name()) == 0) {
            return false;
        }
        Instant now = now();
        session.ticketResolutionMapper().insert(new TicketResolutionEntity(ticketId, outcome.name(), now, actor, reason));
        session.ticketHandlerMapper().closeAll(ticketId, now);
        return true;
    }

    private static @NotNull TicketStage currentStage(@NotNull SqlSessionWrapper session, long ticketId) {
        return session.ticketMapper().selectById(ticketId).map(entity -> TicketStage.valueOf(entity.stage()))
                .orElse(TicketStage.FINISHED);
    }

    private static @NotNull Ticket reload(@NotNull SqlSessionWrapper session, long ticketId) {
        return TicketRepository.toTicket(session, session.ticketMapper().selectById(ticketId).orElseThrow());
    }

    /** DATETIME columns keep whole seconds, so times are truncated before they are compared or stored. */
    private @NotNull Instant now() {
        return this.clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private static boolean isDuplicate(@NotNull Throwable thrown, @NotNull String indexName) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLIntegrityConstraintViolationException && cause.getMessage() != null
                    && cause.getMessage().contains(indexName)) {
                return true;
            }
        }
        return false;
    }
}
