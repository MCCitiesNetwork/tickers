package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.network.TestEvents;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ProfileListenerTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final MessageContainer messages = TestMessages.shipped();
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final FakePresence presence = new FakePresence();
    private final List<Profile> recorded = new ArrayList<>();
    private final StaffEffects effects = new StaffEffects(this.settings, this.messages);
    private final FakePlayerState state = new FakePlayerState();
    private final UUID player = UUID.randomUUID();
    private int waiting;
    private Optional<Ticket> leading = Optional.empty();

    private @NotNull ProfileListener listener() {
        return new ProfileListener(this.recorded::add, this.presence,
                () -> CompletableFuture.completedFuture(this.waiting),
                staff -> CompletableFuture.completedFuture(this.leading), this.effects, this.messages, this.settings,
                "lobby", Clock.fixed(NOW, ZoneOffset.UTC), Runnable::run, Runnable::run);
    }

    @Test
    void joiningRecordsTheProfileAndPresence() {
        listener().joined(this.player, "Steve", true, this.state);

        Assertions.assertEquals(List.of(new Profile(this.player, "Steve", "lobby", NOW, true, Optional.empty())),
                this.recorded);
        Assertions.assertEquals(Optional.of(new PresenceEntry("lobby", true, Optional.empty(), true)),
                this.presence.of(this.player));
    }

    @Test
    void staffAreToldHowManyTicketsAreWaitingOnJoin() {
        this.waiting = 3;

        listener().joined(this.player, "Mod", true, this.state);

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_MANY,
                MessageContainer.value("count", "3"))), this.state.received);
    }

    @Test
    void oneWaitingTicketUsesTheSingularWordingAndNoneSaysSo() {
        this.waiting = 1;
        listener().joined(this.player, "Mod", true, this.state);
        this.waiting = 0;
        listener().joined(this.player, "Mod", true, this.state);

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_ONE),
                this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_NONE)), this.state.received);
    }

    @Test
    void playersWhoAreNotStaffAreToldNothing() {
        this.waiting = 3;

        listener().joined(this.player, "Steve", false, this.state);

        Assertions.assertTrue(this.state.received.isEmpty());
    }

    @Test
    void withTheJoinNoticeOffStaffAreToldNothing() {
        TicketSettings defaults = TestSettings.defaults();
        this.settings.set(new TicketSettings(defaults.types(), defaults.description(), defaults.autoTeleport(),
                defaults.invulnerability(), defaults.newTicketSound(), defaults.blockWithoutStaff(), false,
                defaults.timeZone(), defaults.rejectReasons(), defaults.queuePageSize()));
        this.waiting = 3;

        listener().joined(this.player, "Mod", true, this.state);

        Assertions.assertTrue(this.state.received.isEmpty());
    }

    @Test
    void aStaffMemberWhoJoinsWhileLeadingATicketIsMadeInvulnerableAgain() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        TicketSettings defaults = TestSettings.defaults();
        this.settings.set(new TicketSettings(defaults.types(), defaults.description(), defaults.autoTeleport(),
                defaults.invulnerability(), defaults.newTicketSound(), defaults.blockWithoutStaff(), false,
                defaults.timeZone(), defaults.rejectReasons(), defaults.queuePageSize()));

        listener().joined(this.player, "Mod", true, this.state);

        Assertions.assertTrue(this.state.isInvulnerable());
    }

    @Test
    void leavingRemovesPresence() {
        ProfileListener listener = listener();
        listener.joined(this.player, "Steve", false, this.state);

        listener.left(this.player);

        Assertions.assertEquals(Optional.empty(), this.presence.of(this.player));
    }
}
