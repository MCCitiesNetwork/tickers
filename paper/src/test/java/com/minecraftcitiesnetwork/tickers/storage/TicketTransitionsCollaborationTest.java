package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import com.minecraftcitiesnetwork.tickers.ticket.JoinResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.TransferResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketTransitionsCollaborationTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final UUID owner = UUID.randomUUID();
    private final UUID lead = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private TicketTransitions transitions;
    private TicketRepository repository;
    private TicketTypes types;

    @BeforeEach
    void setUp() {
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.transitions = new TicketTransitions(database, Clock.fixed(NOW, ZoneOffset.UTC), this.settings,
                new AtomicReference<>(TestShops.shipped()));
        this.repository = new TicketRepository(database);
    }

    private long open(@NotNull UUID by) {
        return ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), by, "question",
                "help me", "lobby", 0)).ticket().id();
    }

    private long claimed() {
        long id = open(this.owner);
        Assertions.assertInstanceOf(ClaimResult.Claimed.class, this.transitions.claim(id, this.lead));
        return id;
    }

    private void addMentor(@NotNull UUID mentor, @NotNull UUID mentee) {
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.mentorshipMapper().insertIfAbsent(new MentorshipEntity(mentor, mentee, null, NOW));
        }
    }

    // --- transfer

    @Test
    void aTransferMovesTheLeadAndKeepsThePreviousLeadAsAClosedRow() {
        long id = claimed();

        TransferResult result = this.transitions.transfer(this.lead, this.other);

        TransferResult.Transferred transferred = Assertions.assertInstanceOf(TransferResult.Transferred.class, result);
        Assertions.assertEquals(Optional.of(this.other), transferred.ticket().lead());
        Assertions.assertEquals(TicketStage.IN_PROGRESS, transferred.ticket().stage());
        Assertions.assertEquals(this.lead, transferred.from());
        // The previous lead stays in the history, so they are credited when the ticket is resolved.
        try (SqlSessionWrapper session = database.openSession(true)) {
            List<TicketHandlerEntity> rows = session.ticketHandlerMapper().selectAllOf(id);
            Assertions.assertEquals(List.of(this.lead, this.other), rows.stream().map(TicketHandlerEntity::staffUuid).toList());
            Assertions.assertNotNull(rows.getFirst().leftTime());
            Assertions.assertNull(rows.get(1).leftTime());
        }
        Assertions.assertTrue(this.repository.ledBy(this.lead).isEmpty());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aTicketOnHoldStaysOnHoldWhenTransferred() {
        long id = claimed();
        this.transitions.hold(id, HoldParty.OWNER, NOW.plusSeconds(600));

        TransferResult.Transferred transferred = Assertions.assertInstanceOf(TransferResult.Transferred.class,
                this.transitions.transfer(this.lead, this.other));

        Assertions.assertEquals(TicketStage.ON_HOLD, transferred.ticket().stage());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void onlyTheLeadCanTransferAndNotToTheOwnerOrThemselves() {
        long id = claimed();

        Assertions.assertInstanceOf(TransferResult.NotLeading.class, this.transitions.transfer(this.other, this.lead));
        Assertions.assertInstanceOf(TransferResult.TargetIsOwner.class, this.transitions.transfer(this.lead, this.owner));
        Assertions.assertInstanceOf(TransferResult.TargetBusy.class, this.transitions.transfer(this.lead, this.lead));
        Assertions.assertEquals(Optional.of(this.lead), this.repository.byId(id).orElseThrow().lead());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aTransferToSomeoneLeadingAnotherTicketIsTargetBusyAndChangesNothing() {
        long id = claimed();
        long second = open(UUID.randomUUID());
        this.transitions.claim(second, this.other);

        Assertions.assertInstanceOf(TransferResult.TargetBusy.class, this.transitions.transfer(this.lead, this.other));

        Assertions.assertEquals(Optional.of(this.lead), this.repository.byId(id).orElseThrow().lead());
        StageAgreement.assertConsistent(id);
        StageAgreement.assertConsistent(second);
    }

    @Test
    void aTransferToSomeoneWhoseOwnTicketIsBeingHandledIsRefused() {
        claimed();
        long theirs = open(this.other);
        this.transitions.claim(theirs, UUID.randomUUID());

        Assertions.assertInstanceOf(TransferResult.TargetOwnTicketHandled.class,
                this.transitions.transfer(this.lead, this.other));
    }

    @Test
    void theNewLeadsOwnWaitingTicketIsSuspendedAndAHelperBecomingLeadIsNotCountedTwice() {
        long id = claimed();
        long theirs = open(this.other);
        this.transitions.joinAsHelper(id, this.other, true);

        TransferResult.Transferred transferred = Assertions.assertInstanceOf(TransferResult.Transferred.class,
                this.transitions.transfer(this.lead, this.other));

        Assertions.assertEquals(TicketStage.SUSPENDED, this.repository.byId(theirs).orElseThrow().stage());
        Assertions.assertEquals(List.of(), this.repository.helpersOf(id));
        Assertions.assertEquals(Optional.of(this.other), transferred.ticket().lead());
        StageAgreement.assertConsistent(id);
        StageAgreement.assertConsistent(theirs);
    }

    // --- helpers

    @Test
    void aMentorOfTheLeadMayJoinAndAStrangerMayNot() {
        long id = claimed();
        UUID stranger = UUID.randomUUID();
        addMentor(this.other, this.lead);

        Assertions.assertInstanceOf(JoinResult.NotMentor.class, this.transitions.joinAsHelper(id, stranger, false));
        JoinResult.Joined joined = Assertions.assertInstanceOf(JoinResult.Joined.class,
                this.transitions.joinAsHelper(id, this.other, false));

        Assertions.assertEquals(Optional.of(this.lead), joined.ticket().lead());
        Assertions.assertEquals(List.of(this.other), this.repository.helpersOf(id));
        Assertions.assertEquals(List.of(id), this.repository.helpingOn(this.other).stream().map(Ticket::id).toList());
        // Someone allowed to join any ticket needs no mentorship.
        Assertions.assertInstanceOf(JoinResult.Joined.class, this.transitions.joinAsHelper(id, stranger, true));
        StageAgreement.assertConsistent(id);
    }

    @Test
    void mentoringIsOneWayTheMenteeCannotJoinTheirMentorsTicket() {
        long id = claimed();
        addMentor(this.lead, this.other);

        Assertions.assertInstanceOf(JoinResult.NotMentor.class, this.transitions.joinAsHelper(id, this.other, false));
    }

    @Test
    void joiningYourOwnTicketOrOneYouAreAlreadyOnOrOneNobodyHandlesIsRefused() {
        long id = claimed();
        long waiting = open(UUID.randomUUID());

        Assertions.assertInstanceOf(JoinResult.OwnTicket.class, this.transitions.joinAsHelper(id, this.owner, true));
        Assertions.assertInstanceOf(JoinResult.AlreadyOnTicket.class, this.transitions.joinAsHelper(id, this.lead, true));
        this.transitions.joinAsHelper(id, this.other, true);
        Assertions.assertInstanceOf(JoinResult.AlreadyOnTicket.class, this.transitions.joinAsHelper(id, this.other, true));
        Assertions.assertInstanceOf(JoinResult.NoActiveTicket.class,
                this.transitions.joinAsHelper(waiting, this.other, true));
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aHelperMayLeadAnotherTicketAtTheSameTime() {
        long id = claimed();
        long second = open(UUID.randomUUID());
        this.transitions.joinAsHelper(id, this.other, true);

        Assertions.assertInstanceOf(ClaimResult.Claimed.class, this.transitions.claim(second, this.other));
        StageAgreement.assertConsistent(id);
        StageAgreement.assertConsistent(second);
    }

    @Test
    void someoneWhoseOwnTicketIsBeingHandledCannotJoinAndAJoinersWaitingTicketIsSuspended() {
        long id = claimed();
        UUID busy = UUID.randomUUID();
        long handled = open(busy);
        this.transitions.claim(handled, UUID.randomUUID());
        long waiting = open(this.other);

        Assertions.assertInstanceOf(JoinResult.OwnTicketHandled.class, this.transitions.joinAsHelper(id, busy, true));
        JoinResult.Joined joined = Assertions.assertInstanceOf(JoinResult.Joined.class,
                this.transitions.joinAsHelper(id, this.other, true));

        Assertions.assertEquals(Optional.of(waiting), joined.suspendedOwn().map(Ticket::id));
        StageAgreement.assertConsistent(waiting);
    }

    @Test
    void leavingEndsHelpingAndThereIsNothingToLeaveTwice() {
        long id = claimed();
        this.transitions.joinAsHelper(id, this.other, true);

        Assertions.assertEquals(Optional.of(id), this.transitions.leave(this.other).map(Ticket::id));
        Assertions.assertEquals(Optional.empty(), this.transitions.leave(this.other));
        // The lead cannot leave: they must close, drop or transfer.
        Assertions.assertEquals(Optional.empty(), this.transitions.leave(this.lead));
        Assertions.assertEquals(List.of(), this.repository.helpersOf(id));
        StageAgreement.assertConsistent(id);
    }

    @Test
    void closingATicketReleasesItsHelpersAndCreditsThem() {
        long id = claimed();
        this.transitions.joinAsHelper(id, this.other, true);

        FinishResult.Finished finished = Assertions.assertInstanceOf(FinishResult.Finished.class,
                this.transitions.close(this.lead));

        Assertions.assertTrue(this.repository.helpingOn(this.other).isEmpty());
        Assertions.assertTrue(finished.credits().staff().contains(this.lead));
        StageAgreement.assertConsistent(id);
    }
}
