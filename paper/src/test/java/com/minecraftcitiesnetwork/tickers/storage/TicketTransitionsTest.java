package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.ticket.CancelResult;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.RejectResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.ReportDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class TicketTransitionsTest extends AbstractDatabaseTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC);
    private TicketTransitions transitions;
    private TicketRepository repository;
    private TicketTypes types;

    @BeforeEach
    void setUp() {
        this.types = new TicketTypes(new DescriptionRules(new AtomicReference<>(TestSettings.defaults())));
        this.transitions = new TicketTransitions(database, this.clock, new AtomicReference<>(TestSettings.defaults()),
                new AtomicReference<>(TestShops.shipped()));
        this.repository = new TicketRepository(database);
    }

    @Test
    void anOpenedTicketIsWaitingAtTheEndOfTheQueue() {
        openHelp(UUID.randomUUID(), 0);

        OpenResult.Opened second = Assertions.assertInstanceOf(OpenResult.Opened.class, openHelp(UUID.randomUUID(), 0));

        Assertions.assertEquals(2, second.position());
        Assertions.assertEquals(TicketStage.WAITING, second.ticket().stage());
        Assertions.assertEquals("help me", second.ticket().description());
        StageAgreement.assertConsistent(second.ticket().id());
    }

    @Test
    void aSecondHelpTicketWhileOneIsOpenIsAlreadyOpen() {
        UUID owner = UUID.randomUUID();
        long first = opened(openHelp(owner, 0)).id();

        OpenResult.AlreadyOpen result = Assertions.assertInstanceOf(OpenResult.AlreadyOpen.class, openHelp(owner, 0));

        Assertions.assertEquals(MessageKeys.HELP_ALREADY_OPEN, result.messageKey());
        Assertions.assertEquals(Optional.of(first), result.existing().map(Ticket::id));
    }

    @Test
    void aHelpTicketAndReportsAboutDifferentPlayersCoexistButNotTwoReportsAboutOnePlayer() {
        UUID owner = UUID.randomUUID();
        UUID reported = UUID.randomUUID();
        openHelp(owner, 0);

        Assertions.assertInstanceOf(OpenResult.Opened.class, openReport(owner, reported));
        Assertions.assertInstanceOf(OpenResult.Opened.class, openReport(owner, UUID.randomUUID()));
        OpenResult.AlreadyOpen duplicate = Assertions.assertInstanceOf(OpenResult.AlreadyOpen.class,
                openReport(owner, reported));
        Assertions.assertEquals(MessageKeys.REPORT_ALREADY_OPEN, duplicate.messageKey());
    }

    @Test
    void aReportStoresWhoWasReported() {
        UUID reported = UUID.randomUUID();
        long id = opened(openReport(UUID.randomUUID(), reported)).id();

        Assertions.assertEquals(Optional.of(new ReportDetails(reported)), this.repository.details(this.types.report(), id));
    }

    @Test
    void openingInsideTheCooldownReportsTheSecondsLeft() {
        UUID owner = UUID.randomUUID();
        openHelp(owner, 60);
        this.transitions.cancel(owner);

        OpenResult.OnCooldown second = Assertions.assertInstanceOf(OpenResult.OnCooldown.class, openHelp(owner, 60));

        Assertions.assertEquals(60, second.secondsLeft());
    }

    @Test
    void cooldownsAreSeparatePerType() {
        UUID owner = UUID.randomUUID();
        openHelp(owner, 60);

        Assertions.assertInstanceOf(OpenResult.Opened.class, openReport(owner, UUID.randomUUID()));
    }

    @Test
    void claimingMakesTheClaimantTheLead() {
        UUID staff = UUID.randomUUID();
        long id = opened(openHelp(UUID.randomUUID(), 0)).id();

        ClaimResult.Claimed claimed = Assertions.assertInstanceOf(ClaimResult.Claimed.class,
                this.transitions.claim(id, staff));

        Assertions.assertEquals(TicketStage.IN_PROGRESS, claimed.ticket().stage());
        Assertions.assertEquals(Optional.of(staff), claimed.ticket().lead());
        Assertions.assertEquals(Optional.of(id), this.repository.ledBy(staff).map(Ticket::id));
        StageAgreement.assertConsistent(id);
    }

    @Test
    void claimingYourOwnTicketIsRefused() {
        UUID owner = UUID.randomUUID();
        long id = opened(openHelp(owner, 0)).id();

        Assertions.assertInstanceOf(ClaimResult.OwnTicket.class, this.transitions.claim(id, owner));
        StageAgreement.assertConsistent(id);
    }

    @Test
    void claimingAnAlreadyClaimedTicketIsAlreadyClaimed() {
        long id = opened(openHelp(UUID.randomUUID(), 0)).id();
        this.transitions.claim(id, UUID.randomUUID());

        Assertions.assertInstanceOf(ClaimResult.AlreadyClaimed.class, this.transitions.claim(id, UUID.randomUUID()));
    }

    @Test
    void aStaffMemberAlreadyLeadingCannotClaimAnotherAndTheSecondTicketStaysWaiting() {
        UUID staff = UUID.randomUUID();
        long first = opened(openHelp(UUID.randomUUID(), 0)).id();
        long second = opened(openHelp(UUID.randomUUID(), 0)).id();
        this.transitions.claim(first, staff);

        Assertions.assertInstanceOf(ClaimResult.AlreadyLeading.class, this.transitions.claim(second, staff));

        Assertions.assertEquals(TicketStage.WAITING, this.repository.byId(second).orElseThrow().stage());
        StageAgreement.assertConsistent(second);
    }

    // Repeated because the race only shows on some interleavings.
    @RepeatedTest(25)
    void twoConcurrentClaimsOnOneTicketHaveExactlyOneWinner() throws Exception {
        long id = opened(openHelp(UUID.randomUUID(), 0)).id();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<ClaimResult> a = pool.submit(() -> this.transitions.claim(id, UUID.randomUUID()));
            Future<ClaimResult> b = pool.submit(() -> this.transitions.claim(id, UUID.randomUUID()));
            long winners = Stream.of(a.get(), b.get()).filter(ClaimResult.Claimed.class::isInstance).count();

            Assertions.assertEquals(1, winners);
            StageAgreement.assertConsistent(id);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aStaffMemberWhoseOwnTicketIsBeingHandledCannotClaimAnother() {
        UUID staff = UUID.randomUUID();
        long own = opened(openHelp(staff, 0)).id();
        this.transitions.claim(own, UUID.randomUUID());
        long other = opened(openHelp(UUID.randomUUID(), 0)).id();

        Assertions.assertInstanceOf(ClaimResult.OwnTicketHandled.class, this.transitions.claim(other, staff));
    }

    @Test
    void cancellingAWaitingTicketFinishesItAndFreesTheOwnerToOpenAnother() {
        UUID owner = UUID.randomUUID();
        long id = opened(openHelp(owner, 0)).id();

        Assertions.assertInstanceOf(CancelResult.Cancelled.class, this.transitions.cancel(owner));

        StageAgreement.assertConsistent(id);
        Assertions.assertInstanceOf(OpenResult.Opened.class, openHelp(owner, 0));
    }

    @Test
    void cancellingWithNoTicketOrAClaimedTicketIsRefused() {
        UUID owner = UUID.randomUUID();
        Assertions.assertInstanceOf(CancelResult.NoTicket.class, this.transitions.cancel(owner));
        long id = opened(openHelp(owner, 0)).id();
        this.transitions.claim(id, UUID.randomUUID());

        CancelResult.NotCancellable result = Assertions.assertInstanceOf(CancelResult.NotCancellable.class,
                this.transitions.cancel(owner));
        Assertions.assertEquals(TicketStage.IN_PROGRESS, result.stage());
    }

    @Test
    void rejectingAWaitingTicketRecordsTheReasonAndASecondRejectionIsRefused() throws Exception {
        long id = opened(openHelp(UUID.randomUUID(), 0)).id();

        Assertions.assertInstanceOf(RejectResult.Rejected.class,
                this.transitions.reject(id, UUID.randomUUID(), "Duplicate ticket"));

        StageAgreement.assertConsistent(id);
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals("Duplicate ticket",
                    session.ticketResolutionMapper().selectByTicket(id).orElseThrow().rejectReason());
        }
        RejectResult.NotWaiting again = Assertions.assertInstanceOf(RejectResult.NotWaiting.class,
                this.transitions.reject(id, null, "again"));
        Assertions.assertEquals(TicketStage.FINISHED, again.stage());
    }

    @Test
    void droppingReleasesTheLeadWhoCanThenClaimAgain() {
        UUID staff = UUID.randomUUID();
        long first = opened(openHelp(UUID.randomUUID(), 0)).id();
        long second = opened(openHelp(UUID.randomUUID(), 0)).id();
        this.transitions.claim(first, staff);

        Assertions.assertInstanceOf(FinishResult.Finished.class, this.transitions.drop(staff));

        StageAgreement.assertConsistent(first);
        Assertions.assertInstanceOf(ClaimResult.Claimed.class, this.transitions.claim(second, staff));
    }

    @Test
    void closingFinishesTheTicketAsResolvedAndDroppingOrClosingWithoutOneIsNotLeading() {
        UUID staff = UUID.randomUUID();
        Assertions.assertInstanceOf(FinishResult.NotLeading.class, this.transitions.drop(staff));
        Assertions.assertInstanceOf(FinishResult.NotLeading.class, this.transitions.close(staff));
        long id = opened(openHelp(UUID.randomUUID(), 0)).id();
        this.transitions.claim(id, staff);

        FinishResult.Finished closed = Assertions.assertInstanceOf(FinishResult.Finished.class,
                this.transitions.close(staff));

        Assertions.assertEquals(TicketStage.FINISHED, closed.ticket().stage());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals("RESOLVED", session.ticketResolutionMapper().selectByTicket(id).orElseThrow().outcome());
        }
        Assertions.assertEquals(1, this.repository.finishedAllTime());
        StageAgreement.assertConsistent(id);
    }

    private @NotNull OpenResult openHelp(@NotNull UUID owner, long cooldownSeconds) {
        return this.transitions.open(this.types.help(), new HelpDetails(), owner, "question", "help me", "lobby",
                cooldownSeconds);
    }

    private @NotNull OpenResult openReport(@NotNull UUID owner, @NotNull UUID reported) {
        return this.transitions.open(this.types.report(), new ReportDetails(reported), owner, "report", "griefing",
                "lobby", 0);
    }

    private static @NotNull Ticket opened(@NotNull OpenResult result) {
        return Assertions.assertInstanceOf(OpenResult.Opened.class, result).ticket();
    }
}
