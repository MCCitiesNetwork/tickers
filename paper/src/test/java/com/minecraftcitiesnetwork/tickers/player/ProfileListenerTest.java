package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestTiers;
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
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Level;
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
    private boolean onDuty = true;
    private Consumer<Profile> recordProfile = this.recorded::add;
    private Executor ioExecutor = Runnable::run;
    private Executor mainThread = Runnable::run;
    private final RecordingLog log = new RecordingLog();
    private int waiting;
    private Optional<Ticket> leading = Optional.empty();
    private boolean databaseDown;

    private @NotNull ProfileListener listener() {
        return new ProfileListener(this.recordProfile, new PresenceWriter(this.presence, "lobby", Runnable::run,
                this.log.logger()), () -> CompletableFuture.completedFuture(this.waiting),
                new EventEffects(staff -> this.databaseDown
                        ? CompletableFuture.failedFuture(new IllegalStateException("database down"))
                        : CompletableFuture.completedFuture(this.leading), this.mainThread,
                        (staff, ticket) -> { }, staff -> { }, this.log.logger()),
                this.effects, this.messages, this.settings,
                "lobby", Clock.fixed(NOW, ZoneOffset.UTC), this.ioExecutor, this.mainThread, staff -> this.onDuty,
                new AtomicReference<>(TestTiers.shipped()), this.log.logger());
    }

    @Test
    void aStaffMemberWhoLeavesBeforeTheirTicketIsLookedUpGetsNoEffects() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        List<Runnable> backOnMain = new ArrayList<>();
        this.mainThread = backOnMain::add;
        ProfileListener listener = listener();

        listener.joined(this.player, "Steve", true, Optional.empty(), this.state);
        this.state.connected = false;
        listener.left(this.player, this.state);
        // One staff member's turns queue behind each other, so running one can hand over the next.
        while (!backOnMain.isEmpty()) {
            backOnMain.removeFirst().run();
        }

        Assertions.assertFalse(this.state.isInvulnerable());
        Assertions.assertTrue(this.state.received.isEmpty());
        // And nothing is noted on them that a later visit would have to undo.
        FakePlayerState later = this.state.nextVisit();
        this.effects.stopHandling(later);
        Assertions.assertTrue(later.received.isEmpty());
    }

    @Test
    void aStaffMemberWhoLeftAndCameBackGetsEffectsOnTheirNewVisitWithoutBeingToldAgain() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        this.settings.set(TestSettings.with("join-notice", false));
        List<Runnable> backOnMain = new ArrayList<>();
        this.mainThread = backOnMain::add;
        ProfileListener listener = listener();
        FakePlayerState rejoined = new FakePlayerState();

        listener.joined(this.player, "Steve", true, Optional.empty(), this.state);
        this.state.connected = false;
        listener.left(this.player, this.state);
        listener.joined(this.player, "Steve", true, Optional.empty(), rejoined);
        // One staff member's turns queue behind each other, so running one can hand over the next.
        while (!backOnMain.isEmpty()) {
            backOnMain.removeFirst().run();
        }

        // The first visit's player object is dead: nothing is done to it.
        Assertions.assertFalse(this.state.isInvulnerable());
        Assertions.assertTrue(this.state.received.isEmpty());
        Assertions.assertTrue(rejoined.isInvulnerable());
        // A server switch or a rejoin mid-ticket changes nothing they need telling about.
        Assertions.assertTrue(rejoined.received.isEmpty());
    }

    @Test
    void aStaffMemberOnlineWhenThePluginIsEnabledAgainGetsTheirEffectsBackWithoutBeingTold() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        ProfileListener listener = listener();
        listener.joined(this.player, "Steve", true, Optional.empty(), this.state);
        this.state.received.clear();
        // The plugin is disabled while the server keeps running, then enabled again.
        this.effects.leavingAll(List.of(this.state), this.log.logger());
        Assertions.assertFalse(this.state.isInvulnerable());

        listener().restoreEffects(this.player, true, this.state);

        Assertions.assertTrue(this.state.isInvulnerable());
        Assertions.assertTrue(this.state.received.isEmpty());
    }

    @Test
    void aStaffMemberWhoLeavesMidTicketIsNotSavedInvulnerableAndGetsItBackOnlyWhileTheTicketIsTheirs() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        ProfileListener listener = listener();
        listener.joined(this.player, "Steve", true, Optional.empty(), this.state);
        Assertions.assertTrue(this.state.isInvulnerable());

        this.state.connected = false;
        listener.left(this.player, this.state);
        // The game saves them now. The ticket is finished while they are away.
        FakePlayerState back = this.state.nextVisit();
        this.leading = Optional.empty();
        listener.joined(this.player, "Steve", true, Optional.empty(), back);

        Assertions.assertFalse(back.isInvulnerable());
    }

    @Test
    void aStaffMemberTheServerLeftInvulnerableLosesItOnJoinWhenTheDatabaseCannotSayWhatTheyHandle() {
        // Invulnerable and flying for a ticket when the server crashed. The ticket may have finished since.
        this.effects.startHandling(this.state);
        this.effects.toggleFlight(this.state);
        FakePlayerState back = this.state.nextVisit();
        this.databaseDown = true;

        listener().joined(this.player, "Steve", true, Optional.empty(), back);

        Assertions.assertFalse(back.isInvulnerable());
        Assertions.assertFalse(back.isMarked(EffectMark.INVULNERABLE));
        Assertions.assertFalse(back.isMarked(EffectMark.FLIGHT));
    }

    @Test
    void whenTheDatabaseCannotSayInvulnerabilityFromElsewhereIsLeftAloneOnJoin() {
        this.state.setInvulnerable(true);
        this.databaseDown = true;

        listener().joined(this.player, "Steve", true, Optional.empty(), this.state);

        Assertions.assertTrue(this.state.isInvulnerable());
    }

    @Test
    void someoneWhoIsNoLongerStaffLosesWhatTheServerLeftOnThemWhenItStopped() {
        // Invulnerable for a ticket when the server crashed, and demoted before they came back.
        this.effects.startHandling(this.state);
        FakePlayerState back = this.state.nextVisit();

        listener().joined(this.player, "Steve", false, Optional.empty(), back);

        Assertions.assertFalse(back.isInvulnerable());
    }

    @Test
    void leavingDoesNotRemoveThePresenceAnotherServerWrote() {
        ProfileListener listener = listener();
        listener.joined(this.player, "Steve", false, Optional.empty(), this.state);
        // The player switched server, and the other server's join was written first.
        this.presence.online(this.player, "survival");

        listener.left(this.player, this.state);

        Assertions.assertEquals("survival", this.presence.of(this.player).orElseThrow().server());
    }

    @Test
    void aProfileThatCannotBeStoredDoesNotCostThePlayerTheirPresence() {
        this.recordProfile = profile -> {
            throw new IllegalStateException("database down");
        };
        ProfileListener listener = listener();

        listener.joined(this.player, "Steve", false, Optional.empty(), this.state);

        Assertions.assertTrue(this.presence.of(this.player).isPresent());
        // Through the plugin's logger, where an operator looks, not a pool thread's stack trace on stderr.
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
    }

    @Test
    void effectsThatCannotBeRestoredOnJoinAreLoggedNotLost() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        this.settings.set(TestSettings.with("join-notice", false));
        IllegalStateException broken = new IllegalStateException("player object in a bad state");
        FakePlayerState failing = new FakePlayerState();
        failing.onSetInvulnerable = () -> {
            throw broken;
        };

        listener().joined(this.player, "Steve", true, Optional.empty(), failing);

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void aStaffMembersTierIsRecordedInTheirProfileAndTheirPresence() {
        listener().joined(this.player, "Steve", true, Optional.of("moderator"), this.state);

        Assertions.assertEquals(Optional.of("moderator"), this.recorded.getFirst().tier());
        Assertions.assertEquals(Optional.of("moderator"), this.presence.of(this.player).orElseThrow().tier());
    }

    @Test
    void aStaffMemberWhoJoinsWhileOffDutyIsPresentButOffDuty() {
        this.onDuty = false;

        listener().joined(this.player, "Steve", true, Optional.empty(), this.state);

        Assertions.assertEquals(Optional.of(new PresenceEntry("lobby", true, Optional.empty(), false)),
                this.presence.of(this.player));
        Assertions.assertTrue(this.presence.knownUnstaffed());
    }

    @Test
    void joiningRecordsTheProfileAndPresence() {
        listener().joined(this.player, "Steve", true, Optional.empty(), this.state);

        Assertions.assertEquals(List.of(new Profile(this.player, "Steve", "lobby", NOW, true, Optional.empty())),
                this.recorded);
        Assertions.assertEquals(Optional.of(new PresenceEntry("lobby", true, Optional.empty(), true)),
                this.presence.of(this.player));
    }

    @Test
    void staffAreToldHowManyTicketsAreWaitingOnJoin() {
        this.waiting = 3;

        listener().joined(this.player, "Mod", true, Optional.empty(), this.state);

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_MANY,
                MessageContainer.value("count", "3"))), this.state.received);
    }

    @Test
    void oneWaitingTicketUsesTheSingularWordingAndNoneSaysSo() {
        this.waiting = 1;
        listener().joined(this.player, "Mod", true, Optional.empty(), this.state);
        this.waiting = 0;
        listener().joined(this.player, "Mod", true, Optional.empty(), this.state);

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_ONE),
                this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_NONE)), this.state.received);
    }

    @Test
    void playersWhoAreNotStaffAreToldNothing() {
        this.waiting = 3;

        listener().joined(this.player, "Steve", false, Optional.empty(), this.state);

        Assertions.assertTrue(this.state.received.isEmpty());
    }

    @Test
    void withTheJoinNoticeOffStaffAreToldNothing() {
        this.settings.set(TestSettings.with("join-notice", false));
        this.waiting = 3;

        listener().joined(this.player, "Mod", true, Optional.empty(), this.state);

        Assertions.assertTrue(this.state.received.isEmpty());
    }

    @Test
    void aStaffMemberWhoJoinsWhileLeadingATicketIsMadeInvulnerableAgain() {
        this.leading = Optional.of(TestEvents.waitingTicket(UUID.randomUUID()));
        this.settings.set(TestSettings.with("join-notice", false));

        listener().joined(this.player, "Mod", true, Optional.empty(), this.state);

        Assertions.assertTrue(this.state.isInvulnerable());
    }

    @Test
    void leavingRemovesPresence() {
        ProfileListener listener = listener();
        listener.joined(this.player, "Steve", false, Optional.empty(), this.state);

        listener.left(this.player, this.state);

        Assertions.assertEquals(Optional.empty(), this.presence.of(this.player));
    }
}
