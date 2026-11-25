package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StaffEffectsTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final StaffEffects effects = new StaffEffects(this.settings, this.messages);
    private final UUID staff = UUID.randomUUID();
    private final FakePlayerState player = new FakePlayerState();

    @Test
    void handlingMakesStaffInvulnerableAndStoppingUndoesItWithAMessageEachWay() {
        this.effects.startHandling(this.staff, this.player);
        Assertions.assertTrue(this.player.isInvulnerable());

        this.effects.stopHandling(this.staff, this.player);
        Assertions.assertFalse(this.player.isInvulnerable());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_ON),
                this.messages.messageFor(MessageKeys.EFFECTS_INVULNERABLE_OFF)), this.player.received);
    }

    @Test
    void invulnerabilityFromElsewhereIsLeftAloneWhenHandlingStops() {
        this.player.setInvulnerable(true);

        this.effects.startHandling(this.staff, this.player);
        this.effects.stopHandling(this.staff, this.player);

        Assertions.assertTrue(this.player.isInvulnerable());
        Assertions.assertTrue(this.player.received.isEmpty());
    }

    @Test
    void withInvulnerabilityTurnedOffNothingChanges() {
        this.settings.set(TestSettings.with("invulnerability", false));

        this.effects.startHandling(this.staff, this.player);

        Assertions.assertFalse(this.player.isInvulnerable());
    }

    @Test
    void flightTheSystemGrantedIsTakenAwayWhenHandlingStops() {
        this.effects.startHandling(this.staff, this.player);
        this.effects.toggleFlight(this.staff, this.player);
        Assertions.assertTrue(this.player.allowFlight());
        Assertions.assertTrue(this.player.isFlying());

        this.effects.stopHandling(this.staff, this.player);

        Assertions.assertFalse(this.player.allowFlight());
        Assertions.assertFalse(this.player.isFlying());
    }

    @Test
    void stoppingHandlingLeavesFlightTheSystemDidNotGrant() {
        this.player.setAllowFlight(true);

        this.effects.startHandling(this.staff, this.player);
        this.effects.stopHandling(this.staff, this.player);

        Assertions.assertTrue(this.player.allowFlight());
    }

    @Test
    void togglingFlightTwiceTurnsItOffAgain() {
        this.effects.toggleFlight(this.staff, this.player);
        this.effects.toggleFlight(this.staff, this.player);

        Assertions.assertFalse(this.player.allowFlight());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.EFFECTS_FLY_ON),
                this.messages.messageFor(MessageKeys.EFFECTS_FLY_OFF)), this.player.received);
    }

    @Test
    void aForgottenPlayerHasNothingUndoneLater() {
        this.effects.startHandling(this.staff, this.player);
        this.effects.forget(this.staff);

        this.effects.stopHandling(this.staff, this.player);

        // Their state was dropped when they left, so nothing is known to have been set by the system.
        Assertions.assertTrue(this.player.isInvulnerable());
    }

    @Test
    void aPlayerWhoHasLeftIsGivenNothingAndNothingIsRememberedAboutThem() {
        FakePlayerState gone = new FakePlayerState();
        gone.connected = false;
        UUID staff = UUID.randomUUID();

        this.effects.startHandling(staff, gone);
        this.effects.toggleFlight(staff, gone);

        Assertions.assertFalse(gone.isInvulnerable());
        Assertions.assertFalse(gone.allowFlight());
        Assertions.assertTrue(gone.received.isEmpty());
        // Had it been remembered, their next visit would have invulnerability taken away that was never given.
        FakePlayerState nextVisit = new FakePlayerState();
        this.effects.stopHandling(staff, nextVisit);
        Assertions.assertTrue(nextVisit.received.isEmpty());
    }

    @Test
    void stoppingForAPlayerWhoHasLeftOnlyForgetsThem() {
        FakePlayerState visit = new FakePlayerState();
        UUID staff = UUID.randomUUID();
        this.effects.startHandling(staff, visit);
        visit.received.clear();
        visit.connected = false;

        this.effects.stopHandling(staff, visit);

        // A dead player object is not touched, and nothing is left to undo on a later visit.
        Assertions.assertTrue(visit.isInvulnerable());
        Assertions.assertTrue(visit.received.isEmpty());
        FakePlayerState nextVisit = new FakePlayerState();
        this.effects.stopHandling(staff, nextVisit);
        Assertions.assertTrue(nextVisit.received.isEmpty());
    }
}
