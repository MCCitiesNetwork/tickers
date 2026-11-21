package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import com.minecraftcitiesnetwork.tickers.network.FakeLocalPlayers;
import com.minecraftcitiesnetwork.tickers.network.RecordingAudience;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DutyDeliveryTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final MessageContainer messages = TestMessages.shipped();
    private final FakeLocalPlayers players = new FakeLocalPlayers();
    private final List<UUID> refreshed = new ArrayList<>();
    private final DutyDelivery delivery = new DutyDelivery(this.players, this.messages, this.refreshed::add,
            Clock.fixed(NOW, ZoneOffset.UTC), Runnable::run);
    private final UUID staff = UUID.randomUUID();

    @Test
    void whenTimeOffRunsOutTheStaffMemberIsToldAndTheirPresenceIsRefreshed() {
        RecordingAudience audience = this.players.staff(this.staff);

        this.delivery.deliver(new DutyMessage("survival", this.staff, Optional.empty(), DutyMessage.Cause.EXPIRED));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.DUTY_BACK)), audience.received);
        Assertions.assertEquals(List.of(this.staff), this.refreshed);
    }

    @Test
    void aStaffMemberTakenOffDutyBySomeoneElseIsToldForHowLong() {
        RecordingAudience audience = this.players.staff(this.staff);

        this.delivery.deliver(new DutyMessage("survival", this.staff, Optional.of(NOW.plusSeconds(5400)),
                DutyMessage.Cause.OTHER));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.DUTY_SET_OFF,
                MessageContainer.value("duration", "1h 30m"))), audience.received);
    }

    @Test
    void aChangeTheStaffMemberMadeThemselvesOnlyRefreshesTheirPresence() {
        RecordingAudience audience = this.players.staff(this.staff);

        this.delivery.deliver(new DutyMessage("lobby", this.staff, Optional.of(NOW.plusSeconds(600)),
                DutyMessage.Cause.SELF));

        Assertions.assertTrue(audience.received.isEmpty());
        Assertions.assertEquals(List.of(this.staff), this.refreshed);
    }

    @Test
    void aStaffMemberOnAnotherServerIsLeftToThatServer() {
        this.delivery.deliver(new DutyMessage("survival", this.staff, Optional.empty(), DutyMessage.Cause.EXPIRED));

        Assertions.assertTrue(this.refreshed.isEmpty());
    }
}
