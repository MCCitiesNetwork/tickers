package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StaffEffectsTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final StaffEffects effects = new StaffEffects(this.settings, this.messages);
    private final FakePlayerState player = new FakePlayerState();

    @Test
    void handlingMakesStaffInvulnerableAndStoppingUndoesItWithAMessageEachWay() {
        this.effects.startHandling(this.player);
        Assertions.assertTrue(this.player.isInvulnerable());

        this.effects.stopHandling(this.player);
        Assertions.assertFalse(this.player.isInvulnerable());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_ON),
                this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_OFF)), this.player.received);
    }

    @Test
    void invulnerabilityFromElsewhereIsLeftAloneWhenHandlingStops() {
        this.player.setInvulnerable(true);

        this.effects.startHandling(this.player);
        this.effects.stopHandling(this.player);

        Assertions.assertTrue(this.player.isInvulnerable());
        Assertions.assertTrue(this.player.received.isEmpty());
    }

    @Test
    void withInvulnerabilityTurnedOffNothingChanges() {
        this.settings.set(TestSettings.with("invulnerability", false));

        this.effects.startHandling(this.player);

        Assertions.assertFalse(this.player.isInvulnerable());
    }

    @Test
    void flightTheSystemGrantedIsTakenAwayWhenHandlingStops() {
        this.effects.startHandling(this.player);
        this.effects.toggleFlight(this.player);
        Assertions.assertTrue(this.player.allowFlight());
        Assertions.assertTrue(this.player.isFlying());

        this.effects.stopHandling(this.player);

        Assertions.assertFalse(this.player.allowFlight());
        Assertions.assertFalse(this.player.isFlying());
    }

    @Test
    void stoppingHandlingLeavesFlightTheSystemDidNotGrant() {
        this.player.setAllowFlight(true);

        this.effects.startHandling(this.player);
        this.effects.stopHandling(this.player);

        Assertions.assertTrue(this.player.allowFlight());
    }

    @Test
    void togglingFlightTwiceTurnsItOffAgain() {
        this.effects.toggleFlight(this.player);
        this.effects.toggleFlight(this.player);

        Assertions.assertFalse(this.player.allowFlight());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.EFFECTS_FLY_ON),
                this.messages.messageFor(MessageKeys.EFFECTS_FLY_OFF)), this.player.received);
    }

    @Test
    void aStaffMemberWhoLeavesHasTheirEffectsUndoneBeforeTheGameSavesThem() {
        this.effects.startHandling(this.player);
        this.effects.toggleFlight(this.player);
        this.player.received.clear();
        // The quit event: they are no longer connected, and are saved straight after it.
        this.player.connected = false;

        this.effects.leaving(this.player);

        // Saved invulnerable, they would load invulnerable, and the ticket may be finished by then.
        Assertions.assertFalse(this.player.isInvulnerable());
        Assertions.assertFalse(this.player.allowFlight());
        Assertions.assertTrue(this.player.received.isEmpty());
        Assertions.assertFalse(this.player.nextVisit().isInvulnerable());
    }

    @Test
    void leavingDoesNotTakeAwayWhatSomethingElseGave() {
        this.player.setInvulnerable(true);
        this.player.setAllowFlight(true);
        this.effects.startHandling(this.player);

        this.effects.leaving(this.player);

        Assertions.assertTrue(this.player.isInvulnerable());
        Assertions.assertTrue(this.player.allowFlight());
    }

    @Test
    void comingBackWhileStillHandlingGivesInvulnerabilityBackAndStoppingThenTakesItAway() {
        this.effects.startHandling(this.player);
        this.effects.leaving(this.player);
        FakePlayerState back = this.player.nextVisit();

        this.effects.joined(back, true);
        Assertions.assertTrue(back.isInvulnerable());
        // Not told again: they were told when the ticket became theirs, and it still is.
        Assertions.assertTrue(back.received.isEmpty());

        this.effects.stopHandling(back);
        Assertions.assertFalse(back.isInvulnerable());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_OFF)),
                back.received);
    }

    @Test
    void afterAServerThatStoppedWithoutWarningInvulnerabilityIsStillKnownToBeOurs() {
        // Saved invulnerable by an autosave, and never undone: the server crashed.
        this.effects.startHandling(this.player);
        this.effects.toggleFlight(this.player);
        FakePlayerState stillHandling = this.player.nextVisit();
        FakePlayerState ticketOver = this.player.nextVisit();

        this.effects.joined(stillHandling, true);
        Assertions.assertTrue(stillHandling.isInvulnerable());
        // Not told again: nothing changed for them.
        Assertions.assertTrue(stillHandling.received.isEmpty());
        this.effects.stopHandling(stillHandling);
        Assertions.assertFalse(stillHandling.isInvulnerable());

        this.effects.joined(ticketOver, false);
        Assertions.assertFalse(ticketOver.isInvulnerable());
        Assertions.assertFalse(ticketOver.isMarked(EffectMark.FLIGHT));
    }

    @Test
    void joiningWithInvulnerabilityFromElsewhereAndNoTicketLeavesItAlone() {
        this.player.setInvulnerable(true);

        this.effects.joined(this.player, false);

        Assertions.assertTrue(this.player.isInvulnerable());
    }

    @Test
    void aPlayerWhoHasLeftIsGivenNothingAndNothingIsNotedOnThem() {
        FakePlayerState gone = new FakePlayerState();
        gone.connected = false;

        this.effects.startHandling(gone);
        this.effects.toggleFlight(gone);
        this.effects.joined(gone, true);

        Assertions.assertFalse(gone.isInvulnerable());
        Assertions.assertFalse(gone.allowFlight());
        Assertions.assertTrue(gone.received.isEmpty());
        Assertions.assertFalse(gone.isMarked(EffectMark.INVULNERABLE));
    }

    @Test
    void stoppingForAPlayerWhoHasLeftDoesNothingToTheDeadPlayerObject() {
        FakePlayerState visit = new FakePlayerState();
        this.effects.startHandling(visit);
        // They left: the quit undid their effects and they were saved without them.
        this.effects.leaving(visit);
        visit.received.clear();
        visit.connected = false;

        this.effects.stopHandling(visit);

        Assertions.assertTrue(visit.received.isEmpty());
        // And their next visit has nothing left to undo.
        FakePlayerState nextVisit = visit.nextVisit();
        this.effects.stopHandling(nextVisit);
        Assertions.assertTrue(nextVisit.received.isEmpty());
        Assertions.assertFalse(nextVisit.isInvulnerable());
    }

    @Test
    void onePlayerWhoseEffectsCannotBeUndoneAsThePluginIsDisabledDoesNotKeepTheOthers() {
        FakePlayerState broken = new FakePlayerState();
        this.effects.startHandling(broken);
        this.effects.startHandling(this.player);
        broken.onSetInvulnerable = () -> {
            throw new IllegalStateException("gone");
        };
        RecordingLog log = new RecordingLog();

        this.effects.leavingAll(List.of(broken, this.player), log.logger());

        Assertions.assertFalse(this.player.isInvulnerable());
        Assertions.assertEquals(1, log.records().size());
    }
}
