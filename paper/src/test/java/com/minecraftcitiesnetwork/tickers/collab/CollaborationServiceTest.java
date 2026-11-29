package com.minecraftcitiesnetwork.tickers.collab;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TestTiers;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.LocalEventBus;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.network.TicketEventMessage;
import com.minecraftcitiesnetwork.tickers.network.TicketEventType;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.MentorStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.JoinResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.TransferResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CollaborationServiceTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final FakePresence presence = new FakePresence();
    private final List<TicketEventMessage> published = new ArrayList<>();
    private final Set<UUID> offDuty = new HashSet<>();
    private final UUID owner = UUID.randomUUID();
    private final UUID lead = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private TicketTransitions transitions;
    private TicketTypes types;
    private CollaborationService service;
    private MentorService mentors;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.transitions = new TicketTransitions(database, clock, this.settings,
                new AtomicReference<>(TestShops.shipped()));
        LocalEventBus bus = new LocalEventBus(Logger.getLogger("test"));
        bus.subscribe(this.published::add);
        this.service = new CollaborationService(this.transitions, new TicketRepository(database), this.presence, bus,
                staff -> !this.offDuty.contains(staff), new AtomicReference<>(TestTiers.shipped()), "lobby",
                Runnable::run, Logger.getLogger("test"));
        this.mentors = new MentorService(new MentorStore(database), clock, Runnable::run, Logger.getLogger("test"));
    }

    private long open(@NotNull UUID by) {
        return ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), by, "question",
                "help me", "lobby", 0)).ticket().id();
    }

    private long claimed() {
        long id = open(this.owner);
        this.transitions.claim(id, this.lead);
        return id;
    }

    private void staffOnline(@NotNull UUID staff, @NotNull String tier) {
        this.presence.touchAll(Map.of(staff, new PresenceEntry("survival", true, Optional.of(tier), true)));
    }

    private @NotNull List<TicketEventType> types() {
        return this.published.stream().map(TicketEventMessage::type).toList();
    }

    // --- transfer

    @Test
    void aTransferPublishesOnceWithWhoHandedItToWhom() {
        claimed();
        staffOnline(this.other, "helper");

        TransferResult result = this.service.transfer(this.lead, "Mod", this.other).join();

        Assertions.assertInstanceOf(TransferResult.Transferred.class, result);
        Assertions.assertEquals(List.of(TicketEventType.TRANSFERRED), types());
        TicketEventMessage message = this.published.getFirst();
        Assertions.assertEquals(this.lead.toString(), message.data().get(TicketEventMessage.FROM));
        Assertions.assertEquals(this.other.toString(), message.data().get(TicketEventMessage.TO));
        Assertions.assertEquals(Optional.of(this.other), message.ticket().lead());
    }

    @Test
    void aStaffMemberIsHandlingTheTicketTheyLeadOrHelpOnAndNoOther() {
        long ticketId = claimed();
        Assertions.assertTrue(this.mentors.add(this.other, this.lead, Optional.empty()).join());
        this.service.join(this.other, "Senior", this.owner, false).join();

        Assertions.assertTrue(this.service.isHandling(this.lead, ticketId).join());
        Assertions.assertTrue(this.service.isHandling(this.other, ticketId).join());
        Assertions.assertFalse(this.service.isHandling(this.lead, ticketId + 1).join());
        Assertions.assertFalse(this.service.isHandling(UUID.randomUUID(), ticketId).join());
    }

    @Test
    void aTransferToSomeoneOfflineOffDutyOrNotStaffIsRefusedWithThatReasonAndPublishesNothing() {
        claimed();

        Assertions.assertInstanceOf(TransferResult.TargetOffline.class,
                this.service.transfer(this.lead, "Mod", this.other).join());
        this.presence.online(this.other, "lobby");
        Assertions.assertInstanceOf(TransferResult.NotStaff.class,
                this.service.transfer(this.lead, "Mod", this.other).join());
        staffOnline(this.other, "helper");
        this.offDuty.add(this.other);
        Assertions.assertInstanceOf(TransferResult.TargetOffDuty.class,
                this.service.transfer(this.lead, "Mod", this.other).join());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void theNewLeadsOwnWaitingTicketIsAnnouncedAsSuspended() {
        claimed();
        long theirs = open(this.other);
        staffOnline(this.other, "helper");

        this.service.transfer(this.lead, "Mod", this.other).join();

        Assertions.assertEquals(List.of(TicketEventType.TRANSFERRED, TicketEventType.SUSPENDED), types());
        Assertions.assertEquals(theirs, this.published.get(1).ticket().id());
    }

    // --- helpers

    @Test
    void aMentorJoinsTheirMenteesTicketByTheOwnersNameAndLeavingIsAnnouncedToo() {
        long id = claimed();
        Assertions.assertTrue(this.mentors.add(this.other, this.lead, Optional.empty()).join());

        JoinResult result = this.service.join(this.other, "Senior", this.owner, false).join();
        Optional<Ticket> left = this.service.leave(this.other, "Senior").join();

        Assertions.assertInstanceOf(JoinResult.Joined.class, result);
        Assertions.assertEquals(Optional.of(id), left.map(Ticket::id));
        Assertions.assertEquals(List.of(TicketEventType.HELPER_JOINED, TicketEventType.HELPER_LEFT), types());
        Assertions.assertEquals(this.other.toString(), this.published.getFirst().data().get(TicketEventMessage.HELPER));
        Assertions.assertTrue(this.service.leave(this.other, "Senior").join().isEmpty());
        Assertions.assertEquals(2, this.published.size());
    }

    @Test
    void joiningAPlayerWithNoTicketBeingHandledIsNoActiveTicket() {
        open(this.owner);

        Assertions.assertInstanceOf(JoinResult.NoActiveTicket.class,
                this.service.join(this.other, "Senior", this.owner, true).join());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void aStaffMemberIsHandlingWhatTheyLeadOrElseWhatTheyHelpOn() {
        long id = claimed();
        this.service.join(this.other, "Senior", this.owner, true).join();

        Assertions.assertEquals(List.of(this.other), this.service.helpersOfLed(this.lead).join());
        Assertions.assertEquals(Optional.of(id), this.service.handling(this.other).join().map(Ticket::id));
        Assertions.assertEquals(Optional.of(id), this.service.handling(this.lead).join().map(Ticket::id));
        Assertions.assertTrue(this.service.handling(UUID.randomUUID()).join().isEmpty());
    }

    // --- mentors

    @Test
    void mentorshipsAreAddedOnceListedAndRemovedAndNobodyMentorsThemselves() {
        Assertions.assertTrue(this.mentors.add(this.other, this.lead, Optional.empty()).join());
        Assertions.assertFalse(this.mentors.add(this.other, this.lead, Optional.empty()).join());
        Assertions.assertFalse(this.mentors.add(this.lead, this.lead, Optional.empty()).join());

        Assertions.assertEquals(List.of(new MentorshipEntry(this.other, this.lead)), this.mentors.list().join());
        Assertions.assertTrue(this.mentors.remove(this.other, this.lead).join());
        Assertions.assertFalse(this.mentors.remove(this.other, this.lead).join());
        Assertions.assertTrue(this.mentors.list().join().isEmpty());
    }

    // --- escalation

    @Test
    void candidatesAreOnlyTheNextTierUpWhoAreFree() {
        claimed();
        UUID free = UUID.randomUUID();
        UUID busy = UUID.randomUUID();
        UUID away = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        UUID sameTier = UUID.randomUUID();
        staffOnline(free, "moderator");
        staffOnline(busy, "moderator");
        staffOnline(away, "moderator");
        staffOnline(admin, "admin");
        staffOnline(sameTier, "helper");
        // A moderator who owns the ticket could never be handed it.
        staffOnline(this.owner, "moderator");
        this.offDuty.add(away);
        this.transitions.claim(open(UUID.randomUUID()), busy);

        EscalationOptions options = this.service.escalationOptions(this.lead, "Mod", Optional.of("helper")).join();

        EscalationOptions.Available available = Assertions.assertInstanceOf(EscalationOptions.Available.class, options);
        Assertions.assertEquals("moderator", available.tier().id());
        Assertions.assertEquals(List.of(new EscalationCandidate(free, "survival")), available.candidates());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void justAfterRedisComesBackNobodyIsCalledOfflineOrUnavailable() {
        claimed();
        // Presence is readable again but still empty: no server has reported its players yet.
        this.presence.settled = false;

        // An empty list of candidates would be a guess, not a fact.
        Assertions.assertInstanceOf(EscalationOptions.Unavailable.class,
                this.service.escalationOptions(this.lead, "Mod", Optional.of("helper")).join());
        Assertions.assertFalse(types().contains(TicketEventType.ESCALATION_UNAVAILABLE));
        // Whether the other staff member is online is not known, so they are not called offline.
        Assertions.assertInstanceOf(TransferResult.Unavailable.class,
                this.service.transfer(this.lead, "Mod", this.other).join());
    }

    @Test
    void whenPresenceCannotBeReadNobodyIsCalledUnavailableForAnEscalation() {
        claimed();
        staffOnline(this.other, "moderator");
        // Settled, and the read itself fails: an empty list of candidates would be a guess.
        this.presence.readable = false;

        Assertions.assertInstanceOf(EscalationOptions.Unavailable.class,
                this.service.escalationOptions(this.lead, "Mod", Optional.of("helper")).join());
        Assertions.assertFalse(types().contains(TicketEventType.ESCALATION_UNAVAILABLE));
    }

    @Test
    void justAfterRedisComesBackSomeoneWhoHasBeenReportedIsTakenAtTheirWord() {
        claimed();
        this.presence.settled = false;

        // Present and not staff: that much is known, however few have been reported.
        this.presence.online(this.other, "lobby");
        Assertions.assertInstanceOf(TransferResult.NotStaff.class,
                this.service.transfer(this.lead, "Mod", this.other).join());

        staffOnline(this.other, "moderator");
        EscalationOptions.Available available = Assertions.assertInstanceOf(EscalationOptions.Available.class,
                this.service.escalationOptions(this.lead, "Mod", Optional.of("helper")).join());
        Assertions.assertEquals(List.of(new EscalationCandidate(this.other, "survival")), available.candidates());
        Assertions.assertInstanceOf(TransferResult.Transferred.class,
                this.service.transfer(this.lead, "Mod", this.other).join());
    }

    @Test
    void whilePresenceCannotBeReadATicketIsHandedToNobody() {
        claimed();
        staffOnline(this.other, "helper");
        this.presence.healthy = false;

        // Nothing says they are staff, and a ticket is never handed over on a guess.
        Assertions.assertInstanceOf(TransferResult.Unavailable.class,
                this.service.transfer(this.lead, "Mod", this.other).join());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void escalatingWithNobodyAvailablePublishesUnavailableWithTheTier() {
        claimed();

        EscalationOptions options = this.service.escalationOptions(this.lead, "Mod", Optional.of("helper")).join();

        Assertions.assertTrue(((EscalationOptions.Available) options).candidates().isEmpty());
        Assertions.assertEquals(List.of(TicketEventType.ESCALATION_UNAVAILABLE), types());
        Assertions.assertEquals("moderator", this.published.getFirst().data().get(TicketEventMessage.TIER));
    }

    @Test
    void theTopTierHasNobodyToEscalateToAndSomeoneNotLeadingHasNothingToEscalate() {
        claimed();

        Assertions.assertInstanceOf(EscalationOptions.NoHigherTier.class,
                this.service.escalationOptions(this.lead, "Mod", Optional.of("admin")).join());
        Assertions.assertInstanceOf(EscalationOptions.NotLeading.class,
                this.service.escalationOptions(this.other, "Mod", Optional.of("helper")).join());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void escalatingHandsTheTicketOverAndPublishesEscalatedNotTransferred() {
        claimed();
        staffOnline(this.other, "moderator");

        EscalateResult result = this.service.escalate(this.lead, "Mod", Optional.of("helper"), this.other).join();

        EscalateResult.Escalated escalated = Assertions.assertInstanceOf(EscalateResult.Escalated.class, result);
        Assertions.assertEquals(Optional.of(this.other), escalated.ticket().lead());
        Assertions.assertEquals(List.of(TicketEventType.ESCALATED), types());
        Assertions.assertEquals("moderator", this.published.getFirst().data().get(TicketEventMessage.TIER));
        Assertions.assertEquals(this.lead.toString(), this.published.getFirst().data().get(TicketEventMessage.FROM));
    }

    @Test
    void escalatingToSomeoneWhoIsNoLongerACandidateIsRefused() {
        claimed();
        staffOnline(this.other, "helper");

        Assertions.assertInstanceOf(EscalateResult.NotAvailable.class,
                this.service.escalate(this.lead, "Mod", Optional.of("helper"), this.other).join());
        Assertions.assertTrue(this.published.isEmpty());
    }
}
