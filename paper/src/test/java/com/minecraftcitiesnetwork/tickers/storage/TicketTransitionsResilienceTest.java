package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.ticket.CancelResult;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.RemovedTicket;
import com.minecraftcitiesnetwork.tickers.ticket.RequeueResult;
import com.minecraftcitiesnetwork.tickers.ticket.ResumeResult;
import com.minecraftcitiesnetwork.tickers.ticket.SuspendResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.ReportDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketTransitionsResilienceTest extends AbstractDatabaseTest {

    private static final Instant START = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final TickingClock clock = new TickingClock(START);
    private TicketTransitions transitions;
    private TicketRepository repository;
    private TicketTypes types;

    @BeforeEach
    void setUp() {
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.transitions = new TicketTransitions(database, this.clock, this.settings,
                new AtomicReference<>(TestShops.shipped()));
        this.repository = new TicketRepository(database);
    }

    // --- holds

    @Test
    void holdingATicketKeepsItsLeadAndResumingPutsItBackInProgress() {
        UUID staff = UUID.randomUUID();
        long id = open(UUID.randomUUID());
        this.transitions.claim(id, staff);

        Ticket held = this.transitions.hold(id, HoldParty.LEAD, START.plusSeconds(600)).orElseThrow();
        Assertions.assertEquals(TicketStage.ON_HOLD, held.stage());
        Assertions.assertEquals(Optional.of(staff), held.lead());
        StageAgreement.assertConsistent(id);

        Ticket resumed = this.transitions.resumeFromHold(id).orElseThrow();
        Assertions.assertEquals(TicketStage.IN_PROGRESS, resumed.stage());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aTicketThatIsNotInProgressCannotBeHeldAndOneNotOnHoldCannotBeResumed() {
        long id = open(UUID.randomUUID());

        Assertions.assertTrue(this.transitions.hold(id, HoldParty.OWNER, START.plusSeconds(600)).isEmpty());
        Assertions.assertTrue(this.transitions.resumeFromHold(id).isEmpty());
        Assertions.assertTrue(this.transitions.requeue(id).isEmpty());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void onlyOneOfTwoHoldsOnTheSameTicketWins() {
        long id = open(UUID.randomUUID());
        this.transitions.claim(id, UUID.randomUUID());

        Assertions.assertTrue(this.transitions.hold(id, HoldParty.LEAD, START.plusSeconds(600)).isPresent());
        Assertions.assertTrue(this.transitions.hold(id, HoldParty.LEAD, START.plusSeconds(600)).isEmpty());
    }

    @Test
    void requeueReturnsTheTicketToItsOriginalPlaceAndReleasesItsLead() {
        UUID staff = UUID.randomUUID();
        long first = open(UUID.randomUUID());
        this.clock.tick();
        long second = open(UUID.randomUUID());
        this.clock.tick();
        open(UUID.randomUUID());
        this.transitions.claim(first, staff);
        this.transitions.hold(first, HoldParty.OWNER, START.plusSeconds(600));

        RequeueResult requeued = this.transitions.requeue(first).orElseThrow();

        Assertions.assertEquals(TicketStage.WAITING, requeued.ticket().stage());
        Assertions.assertEquals(1, requeued.position());
        Assertions.assertEquals(List.of(staff), requeued.released());
        Assertions.assertEquals(Optional.empty(), requeued.ticket().lead());
        StageAgreement.assertConsistent(first);
        // The released lead is free to claim again.
        Assertions.assertInstanceOf(ClaimResult.Claimed.class, this.transitions.claim(second, staff));
    }

    @Test
    void droppingATicketOnHoldFinishesItAndRemovesTheHold() {
        UUID staff = UUID.randomUUID();
        long id = open(UUID.randomUUID());
        this.transitions.claim(id, staff);
        this.transitions.hold(id, HoldParty.OWNER, START.plusSeconds(600));

        Assertions.assertInstanceOf(FinishResult.Finished.class, this.transitions.drop(staff));

        StageAgreement.assertConsistent(id);
    }

    // --- suspension

    @Test
    void claimingSomeoneElsesTicketSuspendsTheClaimantsOwnWaitingTicket() {
        UUID staff = UUID.randomUUID();
        long own = open(staff);
        long other = open(UUID.randomUUID());

        ClaimResult.Claimed claimed = Assertions.assertInstanceOf(ClaimResult.Claimed.class,
                this.transitions.claim(other, staff));

        Assertions.assertEquals(Optional.of(own), claimed.suspendedOwn().map(Ticket::id));
        Assertions.assertEquals(TicketStage.SUSPENDED, this.repository.byId(own).orElseThrow().stage());
        StageAgreement.assertConsistent(own);
        // Nobody can claim it while it is suspended.
        ClaimResult.NotWaiting refused = Assertions.assertInstanceOf(ClaimResult.NotWaiting.class,
                this.transitions.claim(own, UUID.randomUUID()));
        Assertions.assertEquals(TicketStage.SUSPENDED, refused.stage());
    }

    @Test
    void aStaffMemberWithNoTicketOfTheirOwnSuspendsNothingByClaiming() {
        ClaimResult.Claimed claimed = Assertions.assertInstanceOf(ClaimResult.Claimed.class,
                this.transitions.claim(open(UUID.randomUUID()), UUID.randomUUID()));

        Assertions.assertTrue(claimed.suspendedOwn().isEmpty());
    }

    @Test
    void anAutomaticSuspensionIsLiftedOnceItsOwnerHandlesNothingAndKeepsItsPlace() {
        UUID staff = UUID.randomUUID();
        long own = open(staff);
        this.clock.tick();
        long other = open(UUID.randomUUID());
        this.clock.tick();
        open(UUID.randomUUID());
        this.transitions.claim(other, staff);

        Assertions.assertTrue(this.transitions.resumableAutomatically().isEmpty());
        this.transitions.close(staff);
        Assertions.assertEquals(List.of(own), this.transitions.resumableAutomatically());

        RequeueResult resumed = this.transitions.unsuspendAutomatically(own).orElseThrow();
        Assertions.assertEquals(TicketStage.WAITING, resumed.ticket().stage());
        Assertions.assertEquals(1, resumed.position());
        StageAgreement.assertConsistent(own);
        Assertions.assertTrue(this.transitions.unsuspendAutomatically(own).isEmpty());
    }

    @Test
    void aManualSuspensionIsNeverLiftedAutomaticallyButItsOwnerCanResumeIt() {
        UUID owner = UUID.randomUUID();
        long id = open(owner);

        Assertions.assertInstanceOf(SuspendResult.Suspended.class, this.transitions.suspendOwn(owner));
        Assertions.assertInstanceOf(SuspendResult.NothingToSuspend.class, this.transitions.suspendOwn(owner));
        StageAgreement.assertConsistent(id);
        Assertions.assertTrue(this.transitions.resumableAutomatically().isEmpty());
        Assertions.assertTrue(this.transitions.unsuspendAutomatically(id).isEmpty());

        ResumeResult.Resumed resumed = Assertions.assertInstanceOf(ResumeResult.Resumed.class,
                this.transitions.resumeOwn(owner));
        Assertions.assertEquals(1, resumed.position());
        Assertions.assertInstanceOf(ResumeResult.NothingToResume.class, this.transitions.resumeOwn(owner));
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aStaffMemberCannotResumeTheirOwnTicketWhileTheyAreStillHandlingAnother() {
        UUID staff = UUID.randomUUID();
        open(staff);
        this.transitions.claim(open(UUID.randomUUID()), staff);

        Assertions.assertInstanceOf(ResumeResult.StillHandling.class, this.transitions.resumeOwn(staff));
    }

    @Test
    void cancellingASuspendedTicketFinishesItAndRemovesTheSuspension() {
        UUID owner = UUID.randomUUID();
        long id = open(owner);
        this.transitions.suspendOwn(owner);

        Assertions.assertInstanceOf(CancelResult.Cancelled.class, this.transitions.cancel(owner));

        StageAgreement.assertConsistent(id);
    }

    // --- removal

    @Test
    void removeFinishesEveryOpenTicketOfThePlayerIncludingReportsAndThoseBeingHandled() {
        UUID player = UUID.randomUUID();
        UUID staff = UUID.randomUUID();
        long help = open(player);
        long report = ((OpenResult.Opened) this.transitions.open(this.types.report(),
                new ReportDetails(UUID.randomUUID()), player, "report", "griefing", "lobby", 0)).ticket().id();
        long someoneElses = open(UUID.randomUUID());
        this.transitions.claim(help, staff);

        List<RemovedTicket> removed = this.transitions.remove(player, null);

        Assertions.assertEquals(List.of(help, report),
                removed.stream().map(entry -> entry.ticket().id()).sorted().toList());
        // The ticket that was being handled names the staff member it released; the report names nobody.
        Assertions.assertEquals(List.of(staff), removed.stream().filter(entry -> entry.ticket().id() == help)
                .findFirst().orElseThrow().released());
        StageAgreement.assertConsistent(help);
        StageAgreement.assertConsistent(report);
        Assertions.assertEquals(TicketStage.WAITING, this.repository.byId(someoneElses).orElseThrow().stage());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals("REMOVED", session.ticketResolutionMapper().selectByTicket(help).orElseThrow().outcome());
        }
        // The staff member who was handling it is released.
        Assertions.assertInstanceOf(ClaimResult.Claimed.class, this.transitions.claim(someoneElses, staff));
        Assertions.assertTrue(this.transitions.remove(player, null).isEmpty());
    }

    private long open(@NotNull UUID owner) {
        return ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), owner, "question",
                "help me", "lobby", 0)).ticket().id();
    }

    /** A clock that moves only when told to, a second at a time. */
    private static final class TickingClock extends Clock {

        private Instant now;

        TickingClock(@NotNull Instant now) {
            this.now = now;
        }

        void tick() {
            this.now = this.now.plusSeconds(1);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return this.now;
        }
    }
}
