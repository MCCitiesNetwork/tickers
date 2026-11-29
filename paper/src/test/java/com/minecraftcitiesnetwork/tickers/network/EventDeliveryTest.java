package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.api.event.PointsEarnedEvent;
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
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EventDeliveryTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final MessageContainer messages = TestMessages.shipped();
    private final FakeLocalPlayers players = new FakeLocalPlayers();
    private final List<TicketEvent> fired = new ArrayList<>();
    private final Map<UUID, String> knownNames = new HashMap<>();
    private final List<UUID> handlingEnded = new ArrayList<>();
    private final Set<UUID> offDuty = new HashSet<>();
    private final List<UUID> handlingStarted = new ArrayList<>();
    private final RecordingLog log = new RecordingLog();
    private final EventDelivery delivery = delivery(new FixedNames(), this.fired::add);

    private @NotNull EventDelivery delivery(@NotNull NameResolver names, @NotNull Consumer<TicketEvent> firer) {
        return delivery(names, firer, EventDelivery.DEFAULT_LOOKUP_TIMEOUT);
    }

    private @NotNull EventDelivery delivery(@NotNull NameResolver names, @NotNull Consumer<TicketEvent> firer,
                                            @NotNull Duration lookupTimeout) {
        return new EventDelivery(this.players, this.messages, names,
                new AtomicReference<>(TestSettings.defaults()), category -> Component.text(category), firer,
                "lobby", Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC), this.handlingEnded::add,
                staff -> !this.offDuty.contains(staff), (staff, ticket) -> this.handlingStarted.add(staff),
                tier -> Component.text(tier.toUpperCase(Locale.ROOT)), this.log.logger(), lookupTimeout);
    }

    private @NotNull List<UUID> ownersFired() {
        return this.fired.stream().map(event -> event.ticket().owner()).toList();
    }

    @Test
    void eventsAreDeliveredInTheOrderTheyArrivedEvenWhenALaterLookupFinishesFirst() {
        PendingNames names = new PendingNames();
        EventDelivery ordered = delivery(names, this.fired::add);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();

        ordered.deliver(openedWithoutNames(first));
        ordered.deliver(openedWithoutNames(second));
        ordered.deliver(openedWithoutNames(third));
        // Every lookup starts at once: only the deliveries wait for each other.
        Assertions.assertEquals(3, names.pending.size());

        names.pending.get(2).complete(Map.of());
        names.pending.get(1).complete(Map.of());
        Assertions.assertTrue(this.fired.isEmpty());

        names.pending.get(0).complete(Map.of());
        Assertions.assertEquals(List.of(first, second, third), ownersFired());
    }

    @Test
    void anEventThatCannotBeDeliveredDoesNotHoldUpTheNext() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        EventDelivery ordered = delivery(new FixedNames(), event -> {
            if (event.ticket().owner().equals(first)) {
                throw new IllegalStateException("listener broken");
            }
            this.fired.add(event);
        });

        ordered.deliver(openedWithoutNames(first));
        ordered.deliver(openedWithoutNames(second));

        Assertions.assertEquals(List.of(second), ownersFired());
    }

    @Test
    void aLookupThatNeverAnswersIsGivenUpOnSoLaterEventsAreNotHeldForever() throws Exception {
        PendingNames names = new PendingNames();
        CompletableFuture<Void> bothFired = new CompletableFuture<>();
        List<UUID> order = new CopyOnWriteArrayList<>();
        EventDelivery ordered = delivery(names, event -> {
            order.add(event.ticket().owner());
            if (order.size() == 2) {
                bothFired.complete(null);
            }
        }, Duration.ofMillis(50));
        UUID stuck = UUID.randomUUID();
        UUID next = UUID.randomUUID();

        ordered.deliver(openedWithoutNames(stuck));
        ordered.deliver(openedWithoutNames(next));
        names.pending.get(1).complete(Map.of());

        bothFired.get(10, TimeUnit.SECONDS);
        Assertions.assertEquals(List.of(stuck, next), order);
        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());
    }

    /** An OPENED event with no actor name travelling with it, so the owner's name has to be looked up. */
    private static @NotNull TicketEventMessage openedWithoutNames(@NotNull UUID owner) {
        return new TicketEventMessage(TicketEventType.OPENED, "lobby", TestEvents.waitingTicket(owner),
                Optional.empty(), Optional.empty(), 1, Map.of());
    }

    @Test
    void aNameLookupThatFailsStillDeliversWithShortIdsAndWarns() {
        UUID owner = UUID.randomUUID();
        RecordingAudience staffAudience = this.players.staff(UUID.randomUUID());
        IllegalStateException broken = new IllegalStateException("database down");

        delivery(new BrokenNames(() -> CompletableFuture.failedFuture(broken)), this.fired::add)
                .deliver(openedWithoutNames(owner));

        String text = plain(staffAudience.received.getFirst());
        Assertions.assertTrue(text.contains(Names.display(owner, Map.of())), text);
        Assertions.assertInstanceOf(TicketOpenedEvent.class, this.fired.getFirst());
        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void aNameLookupThatThrowsStillDeliversWithShortIdsAndWarns() {
        UUID owner = UUID.randomUUID();
        RecordingAudience staffAudience = this.players.staff(UUID.randomUUID());
        IllegalStateException broken = new IllegalStateException("resolver broken");

        delivery(new BrokenNames(() -> {
            throw broken;
        }), this.fired::add).deliver(openedWithoutNames(owner));

        String text = plain(staffAudience.received.getFirst());
        Assertions.assertTrue(text.contains(Names.display(owner, Map.of())), text);
        Assertions.assertInstanceOf(TicketOpenedEvent.class, this.fired.getFirst());
        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void aRunOfFailedLookupsWarnsOnceAndSaysWhenNamesWorkAgain() {
        BrokenNames names = new BrokenNames(
                () -> CompletableFuture.failedFuture(new IllegalStateException("database down")));
        EventDelivery flaky = delivery(names, this.fired::add);

        flaky.deliver(openedWithoutNames(UUID.randomUUID()));
        flaky.deliver(openedWithoutNames(UUID.randomUUID()));
        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());

        names.broken = false;
        for (int worked = 1; worked < EventDelivery.LOOKUPS_TO_RECOVER; worked++) {
            flaky.deliver(openedWithoutNames(UUID.randomUUID()));
        }
        // Not said after the first that works: one in a run of failures may just have been lucky.
        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());
        flaky.deliver(openedWithoutNames(UUID.randomUUID()));
        Assertions.assertEquals(List.of(Level.WARNING, Level.INFO), this.log.levels());
        Assertions.assertEquals(2 + EventDelivery.LOOKUPS_TO_RECOVER, this.fired.size());
    }

    @Test
    void lookupsThatFailEveryOtherTimeAreOneOutageNotMany() {
        // As when each lookup takes about as long as it is allowed to.
        BrokenNames names = new BrokenNames(
                () -> CompletableFuture.failedFuture(new IllegalStateException("too slow")));
        EventDelivery flapping = delivery(names, this.fired::add);

        for (int event = 0; event < 6; event++) {
            names.broken = event % 2 == 0;
            flapping.deliver(openedWithoutNames(UUID.randomUUID()));
        }

        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());
    }

    @Test
    void aFailedLookupThatWasLoggedWhereItHappenedIsNotLoggedWithItsCauseAgain() {
        // The name resolver logs a database failure itself; its stack trace once is enough.
        RecordingLog resolverLog = new RecordingLog();
        BrokenNames names = new BrokenNames(() -> new LoggedTasks(Runnable::run, resolverLog.logger())
                .supply("read player names", () -> {
                    throw new IllegalStateException("database down");
                }));

        delivery(names, this.fired::add).deliver(openedWithoutNames(UUID.randomUUID()));

        Assertions.assertEquals(List.of(Level.WARNING), this.log.levels());
        Assertions.assertNull(this.log.records().getFirst().getThrown());
        Assertions.assertEquals(1, this.fired.size());
    }

    @Test
    void anEventThatCannotBeDeliveredIsLoggedNotLost() {
        IllegalStateException broken = new IllegalStateException("listener broken");

        delivery(new FixedNames(), event -> {
            throw broken;
        }).deliver(TestEvents.opened("lobby", UUID.randomUUID()));

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void anOpenedTicketAlertsLocalStaffWithASoundButNotOtherPlayersOrItsOwner() {
        UUID staff = UUID.randomUUID();
        UUID bystander = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        RecordingAudience staffAudience = this.players.staff(staff);
        RecordingAudience bystanderAudience = this.players.player(bystander);
        RecordingAudience ownerAudience = this.players.staff(owner);

        this.delivery.deliver(TestEvents.opened("lobby", owner));

        Assertions.assertEquals(1, staffAudience.received.size());
        String text = plain(staffAudience.received.getFirst());
        Assertions.assertTrue(text.contains("Steve"), text);
        Assertions.assertTrue(text.contains("help me"), text);
        Assertions.assertTrue(text.contains("3 waiting"), text);
        Assertions.assertTrue(bystanderAudience.received.isEmpty());
        Assertions.assertTrue(ownerAudience.received.isEmpty());
        Assertions.assertEquals(List.of(staff), this.players.heardSound);
    }

    @Test
    void aDescriptionThatLooksLikeMiniMessageIsShownAsTypedNotParsed() {
        UUID staff = UUID.randomUUID();
        RecordingAudience staffAudience = this.players.staff(staff);
        Ticket ticket = new Ticket(1, "help", "question", UUID.randomUUID(), "<red>look <click:run_command:/op me>here",
                "lobby", Instant.EPOCH, TicketStage.WAITING, Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.OPENED, "lobby", ticket, Optional.empty(),
                Optional.empty(), 1, Map.of()));

        Assertions.assertTrue(plain(staffAudience.received.getFirst()).contains("<red>look <click:run_command:/op me>here"));
    }

    @Test
    void theReportedPlayerIsNeverSentAnythingAndStaffSeeWhoWasReported() {
        UUID staff = UUID.randomUUID();
        UUID reported = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        this.knownNames.put(reported, "Griefer");
        RecordingAudience staffAudience = this.players.staff(staff);
        RecordingAudience reportedAudience = this.players.player(reported);
        Ticket ticket = new Ticket(2, ReportType.ID, "report", owner, "griefing", "lobby", Instant.EPOCH,
                TicketStage.WAITING, Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.OPENED, "lobby", ticket, Optional.of(owner),
                Optional.of("Steve"), 1, Map.of(ReportType.REPORTED_FIELD, reported.toString())));

        Assertions.assertTrue(reportedAudience.received.isEmpty());
        Assertions.assertTrue(plain(staffAudience.received.getFirst()).contains("Reported: Griefer"));
    }

    @Test
    void aClaimTellsTheOwnerAndOtherStaffButNotTheClaimer() {
        UUID owner = UUID.randomUUID();
        UUID claimer = UUID.randomUUID();
        UUID otherStaff = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience claimerAudience = this.players.staff(claimer);
        RecordingAudience otherAudience = this.players.staff(otherStaff);
        Ticket ticket = new Ticket(3, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.IN_PROGRESS,
                Optional.of(claimer));

        this.delivery.deliver(new TicketEventMessage(TicketEventType.CLAIMED, "survival", ticket, Optional.of(claimer),
                Optional.of("Mod"), 0, Map.of()));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_CLAIMED_OWNER,
                MessageContainer.value("staff", "Mod"))), ownerAudience.received);
        Assertions.assertTrue(claimerAudience.received.isEmpty());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_CLAIMED_STAFF,
                MessageContainer.value("staff", "Mod"), MessageContainer.value("owner", "Steve"),
                MessageContainer.value("waiting", "0"))), otherAudience.received);
    }

    @Test
    void aRejectionTellsTheOwnerTheReasonAndFiresTheRejectedEventWithItsOrigin() {
        UUID owner = UUID.randomUUID();
        RecordingAudience ownerAudience = this.players.player(owner);
        Ticket ticket = new Ticket(4, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.FINISHED,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.REJECTED, "survival", ticket, Optional.empty(),
                Optional.of("Console"), 0, Map.of(TicketEventMessage.REASON, "Duplicate ticket")));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_REJECTED_OWNER,
                MessageContainer.value("reason", "Duplicate ticket"))), ownerAudience.received);
        TicketRejectedEvent event = Assertions.assertInstanceOf(TicketRejectedEvent.class, this.fired.getFirst());
        Assertions.assertEquals("Duplicate ticket", event.reason());
        Assertions.assertFalse(event.isLocalOrigin());
    }

    @Test
    void pointsEarnedGoesOnlyToThatStaffMember() {
        UUID earner = UUID.randomUUID();
        UUID otherStaff = UUID.randomUUID();
        RecordingAudience earnerAudience = this.players.staff(earner);
        RecordingAudience otherAudience = this.players.staff(otherStaff);
        Ticket ticket = new Ticket(5, "help", "question", UUID.randomUUID(), "", "lobby", Instant.EPOCH,
                TicketStage.FINISHED, Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.POINTS_EARNED, "survival", ticket,
                Optional.of(earner), Optional.empty(), 0, Map.of(TicketEventMessage.STAFF, earner.toString(),
                TicketEventMessage.POINTS, "1", TicketEventMessage.BALANCE, "7")));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.POINTS_EARNED,
                MessageContainer.value("points", "1"), MessageContainer.value("balance", "7"))), earnerAudience.received);
        Assertions.assertTrue(otherAudience.received.isEmpty());
        PointsEarnedEvent event = Assertions.assertInstanceOf(PointsEarnedEvent.class, this.fired.getFirst());
        Assertions.assertEquals(earner, event.staff());
        Assertions.assertEquals(1, event.points());
        Assertions.assertEquals(7, event.balance());
    }

    @Test
    void whenTheLeadIsAwayTheOwnerIsToldTheMinutesLeftAndWhenTheOwnerIsAwayTheLeadIs() {
        UUID owner = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        this.knownNames.put(lead, "Mod");
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience leadAudience = this.players.staff(lead);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.ON_HOLD,
                Optional.of(lead));

        this.delivery.deliver(new TicketEventMessage(TicketEventType.HELD, "survival", ticket, Optional.empty(),
                Optional.empty(), 0, Map.of(TicketEventMessage.PARTY, "LEAD",
                TicketEventMessage.DEADLINE, NOW.plusSeconds(600).toString())));
        this.delivery.deliver(new TicketEventMessage(TicketEventType.HELD_REMINDER, "survival", ticket, Optional.empty(),
                Optional.empty(), 0, Map.of(TicketEventMessage.PARTY, "OWNER",
                TicketEventMessage.DEADLINE, NOW.plusSeconds(61).toString())));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_HELD_LEAD_AWAY,
                MessageContainer.value("staff", "Mod"), MessageContainer.value("minutes", "10"))), ownerAudience.received);
        // 61 seconds left is shown as 2 minutes: never promise less time than there is.
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_HELD_OWNER_AWAY,
                MessageContainer.value("owner", "Steve"), MessageContainer.value("minutes", "2"))), leadAudience.received);
        // The reminder is not a new event for other plugins: only the hold itself is fired.
        Assertions.assertEquals(1, this.fired.size());
        Assertions.assertInstanceOf(TicketHeldEvent.class, this.fired.getFirst());
    }

    @Test
    void aRequeueTellsTheOwnerTheirPlaceAndReleasesTheHandlerOnThisServer() {
        UUID owner = UUID.randomUUID();
        UUID released = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience releasedAudience = this.players.staff(released);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.WAITING,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.REQUEUED, "survival", ticket, Optional.empty(),
                Optional.empty(), 3, Map.of(TicketEventMessage.POSITION, "1",
                TicketEventMessage.RELEASED, released.toString())));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_REQUEUED_OWNER,
                MessageContainer.value("position", "1"))), ownerAudience.received);
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_REQUEUED_HANDLER,
                MessageContainer.value("owner", "Steve"))), releasedAudience.received);
        Assertions.assertEquals(List.of(released), this.handlingEnded);
        TicketRequeuedEvent event = Assertions.assertInstanceOf(TicketRequeuedEvent.class, this.fired.getFirst());
        Assertions.assertEquals(1, event.position());
    }

    @Test
    void aRemovedTicketTellsItsOwnerAndReleasesWhoeverWasHandlingIt() {
        UUID owner = UUID.randomUUID();
        UUID released = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience releasedAudience = this.players.staff(released);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.FINISHED,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.REMOVED, "lobby", ticket, Optional.empty(),
                Optional.of("Console"), 0, Map.of(TicketEventMessage.RELEASED, released.toString())));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_REMOVED)), ownerAudience.received);
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_REMOVED_HANDLER,
                MessageContainer.value("owner", "Steve"))), releasedAudience.received);
        Assertions.assertEquals(List.of(released), this.handlingEnded);
        Assertions.assertInstanceOf(TicketRemovedEvent.class, this.fired.getFirst());
    }

    @Test
    void offDutyStaffGetNoNewTicketAlertOrSoundAndNoClaimAlert() {
        UUID owner = UUID.randomUUID();
        UUID onDuty = UUID.randomUUID();
        UUID away = UUID.randomUUID();
        RecordingAudience onDutyAudience = this.players.staff(onDuty);
        RecordingAudience awayAudience = this.players.staff(away);
        this.offDuty.add(away);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.WAITING,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.OPENED, "lobby", ticket, Optional.of(owner),
                Optional.of("Steve"), 1, Map.of()));
        this.delivery.deliver(new TicketEventMessage(TicketEventType.CLAIMED, "lobby", ticket,
                Optional.of(UUID.randomUUID()), Optional.of("Mod"), 0, Map.of()));

        Assertions.assertEquals(2, onDutyAudience.received.size());
        Assertions.assertTrue(awayAudience.received.isEmpty());
        Assertions.assertEquals(List.of(onDuty), this.players.heardSound);
    }

    @Test
    void anOwnerWhoSuspendedTheirTicketThemselvesIsNotToldAgain() {
        UUID owner = UUID.randomUUID();
        RecordingAudience ownerAudience = this.players.staff(owner);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.SUSPENDED,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.SUSPENDED, "lobby", ticket, Optional.of(owner),
                Optional.of("Mod"), 0, Map.of()));

        Assertions.assertTrue(ownerAudience.received.isEmpty());
        Assertions.assertEquals(1, this.fired.size());
    }

    @Test
    void aTransferTellsTheOwnerTheNewHandlerAndStartsHandlingForThemOnTheirServer() {
        UUID owner = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        UUID bystander = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        this.knownNames.put(to, "Senior");
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience fromAudience = this.players.staff(from);
        RecordingAudience toAudience = this.players.staff(to);
        RecordingAudience bystanderAudience = this.players.staff(bystander);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.IN_PROGRESS,
                Optional.of(to));

        this.delivery.deliver(new TicketEventMessage(TicketEventType.TRANSFERRED, "lobby", ticket, Optional.of(from),
                Optional.of("Mod"), 2, Map.of(TicketEventMessage.FROM, from.toString(),
                TicketEventMessage.TO, to.toString())));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_CLAIMED_OWNER,
                MessageContainer.value("staff", "Senior"))), ownerAudience.received);
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.TRANSFER_RECEIVED,
                        MessageContainer.value("from", "Mod"), MessageContainer.value("owner", "Steve"))),
                toAudience.received);
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_CLAIMED_STAFF,
                        MessageContainer.value("staff", "Senior"), MessageContainer.value("owner", "Steve"),
                        MessageContainer.value("waiting", "2"))), bystanderAudience.received);
        // The one who handed it over has their own reply.
        Assertions.assertTrue(fromAudience.received.isEmpty());
        Assertions.assertEquals(List.of(to), this.handlingStarted);
        TicketTransferredEvent event = Assertions.assertInstanceOf(TicketTransferredEvent.class, this.fired.getFirst());
        Assertions.assertEquals(from, event.from());
        Assertions.assertEquals(to, event.to());
    }

    @Test
    void anEscalationTellsTheOwnerWhoHasItNowAndTheirTier() {
        UUID owner = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        this.knownNames.put(to, "Senior");
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience toAudience = this.players.staff(to);
        RecordingAudience bystanderAudience = this.players.staff(UUID.randomUUID());
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.IN_PROGRESS,
                Optional.of(to));

        this.delivery.deliver(new TicketEventMessage(TicketEventType.ESCALATED, "lobby", ticket, Optional.of(from),
                Optional.of("Mod"), 0, Map.of(TicketEventMessage.FROM, from.toString(),
                TicketEventMessage.TO, to.toString(), TicketEventMessage.TIER, "moderator")));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_ESCALATED_OWNER,
                MessageContainer.value("staff", "Senior"),
                MessageContainer.markup("tier", Component.text("MODERATOR")))), ownerAudience.received);
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ESCALATE_RECEIVED,
                        MessageContainer.value("from", "Mod"), MessageContainer.value("owner", "Steve"))),
                toAudience.received);
        Assertions.assertTrue(bystanderAudience.received.isEmpty());
        Assertions.assertEquals(List.of(to), this.handlingStarted);
        Assertions.assertEquals("moderator",
                Assertions.assertInstanceOf(TicketEscalatedEvent.class, this.fired.getFirst()).tier());
    }

    @Test
    void aHelperJoiningOrLeavingTellsTheOwnerAndTheLeadButNotTheHelper() {
        UUID owner = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        UUID helper = UUID.randomUUID();
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience leadAudience = this.players.staff(lead);
        RecordingAudience helperAudience = this.players.staff(helper);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.IN_PROGRESS,
                Optional.of(lead));

        this.delivery.deliver(new TicketEventMessage(TicketEventType.HELPER_JOINED, "lobby", ticket,
                Optional.of(helper), Optional.of("Senior"), 0, Map.of(TicketEventMessage.HELPER, helper.toString())));
        this.delivery.deliver(new TicketEventMessage(TicketEventType.HELPER_LEFT, "lobby", ticket,
                Optional.of(helper), Optional.of("Senior"), 0, Map.of(TicketEventMessage.HELPER, helper.toString())));

        List<Component> expected = List.of(
                this.messages.messageFor(MessageKeys.ALERT_HELPER_JOINED, MessageContainer.value("helper", "Senior")),
                this.messages.messageFor(MessageKeys.ALERT_HELPER_LEFT, MessageContainer.value("helper", "Senior")));
        Assertions.assertEquals(expected, ownerAudience.received);
        Assertions.assertEquals(expected, leadAudience.received);
        Assertions.assertTrue(helperAudience.received.isEmpty());
        Assertions.assertEquals(helper,
                Assertions.assertInstanceOf(TicketHelperJoinedEvent.class, this.fired.getFirst()).helper());
        Assertions.assertInstanceOf(TicketHelperLeftEvent.class, this.fired.get(1));
    }

    @Test
    void escalationUnavailableTellsNobodyInChatButIsFiredForOtherPlugins() {
        UUID owner = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        RecordingAudience ownerAudience = this.players.player(owner);
        RecordingAudience leadAudience = this.players.staff(lead);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.IN_PROGRESS,
                Optional.of(lead));

        this.delivery.deliver(new TicketEventMessage(TicketEventType.ESCALATION_UNAVAILABLE, "lobby", ticket,
                Optional.of(lead), Optional.of("Mod"), 0, Map.of(TicketEventMessage.TIER, "moderator")));

        // The lead has the reply to their own command; the request itself goes out through notifications.
        Assertions.assertTrue(ownerAudience.received.isEmpty());
        Assertions.assertTrue(leadAudience.received.isEmpty());
        Assertions.assertEquals("moderator",
                Assertions.assertInstanceOf(TicketEscalationUnavailableEvent.class, this.fired.getFirst()).tier());
    }

    @Test
    void whenATicketIsClosedItsHelpersAreToldAndStopHandling() {
        UUID owner = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        UUID helper = UUID.randomUUID();
        this.knownNames.put(owner, "Steve");
        this.players.player(owner);
        RecordingAudience helperAudience = this.players.staff(helper);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.FINISHED,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.CLOSED, "lobby", ticket, Optional.of(lead),
                Optional.of("Mod"), 0, Map.of(TicketEventMessage.RELEASED, helper.toString())));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_HELPER_ENDED,
                MessageContainer.value("owner", "Steve"))), helperAudience.received);
        Assertions.assertEquals(List.of(helper), this.handlingEnded);
    }

    @Test
    void suspendingAndUnsuspendingTellTheOwner() {
        UUID owner = UUID.randomUUID();
        RecordingAudience ownerAudience = this.players.staff(owner);
        Ticket ticket = new Ticket(6, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.SUSPENDED,
                Optional.empty());

        this.delivery.deliver(new TicketEventMessage(TicketEventType.SUSPENDED, "lobby", ticket, Optional.empty(),
                Optional.empty(), 0, Map.of()));
        this.delivery.deliver(new TicketEventMessage(TicketEventType.UNSUSPENDED, "lobby", ticket, Optional.empty(),
                Optional.empty(), 0, Map.of(TicketEventMessage.POSITION, "2")));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_SUSPENDED),
                this.messages.messageFor(MessageKeys.ALERT_UNSUSPENDED, MessageContainer.value("position", "2"))),
                ownerAudience.received);
    }

    @Test
    void everyEventFiresExactlyOneApiEventAndLocalOnesSaySo() {
        this.delivery.deliver(TestEvents.opened("lobby", UUID.randomUUID()));

        Assertions.assertEquals(1, this.fired.size());
        TicketOpenedEvent event = Assertions.assertInstanceOf(TicketOpenedEvent.class, this.fired.getFirst());
        Assertions.assertTrue(event.isLocalOrigin());
    }

    private static @NotNull String plain(@NotNull Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    /** Resolves only the names the test put in. */
    private final class FixedNames implements NameResolver {

        @Override
        public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> uuids) {
            Map<UUID, Optional<String>> names = new HashMap<>();
            for (UUID uuid : uuids) {
                names.put(uuid, Optional.ofNullable(EventDeliveryTest.this.knownNames.get(uuid)));
            }
            return CompletableFuture.completedFuture(names);
        }
    }

    /** Fails every name lookup the way it is told to, until it is mended. */
    private final class BrokenNames implements NameResolver {

        private final Supplier<CompletableFuture<Map<UUID, Optional<String>>>> failure;
        private boolean broken = true;

        private BrokenNames(@NotNull Supplier<CompletableFuture<Map<UUID, Optional<String>>>> failure) {
            this.failure = failure;
        }

        @Override
        public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> uuids) {
            return this.broken ? this.failure.get() : new FixedNames().namesOf(uuids);
        }
    }

    /** Answers each name lookup only when the test completes it. */
    private static final class PendingNames implements NameResolver {

        private final List<CompletableFuture<Map<UUID, Optional<String>>>> pending = new CopyOnWriteArrayList<>();

        @Override
        public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> uuids) {
            CompletableFuture<Map<UUID, Optional<String>>> lookup = new CompletableFuture<>();
            this.pending.add(lookup);
            return lookup;
        }
    }
}
