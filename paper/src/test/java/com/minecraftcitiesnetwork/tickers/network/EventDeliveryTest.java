package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.api.event.PointsEarnedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EventDeliveryTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final FakeLocalPlayers players = new FakeLocalPlayers();
    private final List<TicketEvent> fired = new ArrayList<>();
    private final Map<UUID, String> knownNames = new HashMap<>();
    private final EventDelivery delivery = new EventDelivery(this.players, this.messages, new FixedNames(),
            new AtomicReference<>(TestSettings.defaults()), category -> Component.text(category), this.fired::add,
            "lobby", Runnable::run);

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
}
