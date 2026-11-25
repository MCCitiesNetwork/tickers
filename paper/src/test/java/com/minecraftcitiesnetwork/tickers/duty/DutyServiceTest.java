package com.minecraftcitiesnetwork.tickers.duty;

import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import com.minecraftcitiesnetwork.tickers.network.LocalEventBus;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.DutyStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DutyServiceTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final List<DutyMessage> published = new ArrayList<>();
    private final DutyCache cache = new DutyCache(this.clock);
    private final UUID staff = UUID.randomUUID();
    private DutyService service;

    @BeforeEach
    void setUp() {
        LocalEventBus bus = new LocalEventBus(Logger.getLogger("test"));
        bus.subscribeDuty(this.cache::apply);
        bus.subscribeDuty(this.published::add);
        this.service = new DutyService(new DutyStore(database), new TicketRepository(database), this.cache, bus,
                "lobby", this.clock, Runnable::run, Logger.getLogger("test"));
    }

    @Test
    void goingOffDutyLastsForTheDurationAndEveryServerHearsOfIt() {
        DutyResult result = this.service.goOff(this.staff, "1h30m", false).join();

        Instant until = NOW.plus(Duration.ofMinutes(90));
        Assertions.assertEquals(new DutyResult.OffDuty(Duration.ofMinutes(90), until), result);
        Assertions.assertEquals(List.of(new DutyMessage("lobby", this.staff, Optional.of(until),
                DutyMessage.Cause.SELF)), this.published);
        Assertions.assertFalse(this.service.isOnDuty(this.staff));
        Assertions.assertEquals(List.of(new StaffDutyEntry(this.staff, until)), this.service.list().join());
    }

    @Test
    void goingOffDutyNeedsAValidDuration() {
        Assertions.assertEquals(new DutyResult.InvalidDuration("soon"),
                this.service.goOff(this.staff, "soon", false).join());
        Assertions.assertEquals(new DutyResult.InvalidDuration("0m"),
                this.service.goOff(this.staff, "0m", false).join());
        Assertions.assertTrue(this.published.isEmpty());
        Assertions.assertTrue(this.service.isOnDuty(this.staff));
    }

    @Test
    void goingOffDutyWhileLeadingIsRefused() {
        AtomicReference<TicketSettings> current = this.settings;
        TicketTransitions transitions = new TicketTransitions(database, this.clock, current,
                new AtomicReference<>(TestShops.shipped()));
        long id = ((OpenResult.Opened) transitions.open(new TicketTypes(new DescriptionRules(current)).help(),
                new HelpDetails(), UUID.randomUUID(), "question", "help", "lobby", 0)).ticket().id();
        transitions.claim(id, this.staff);

        Assertions.assertEquals(new DutyResult.StillLeading(), this.service.goOff(this.staff, "30m", false).join());
        Assertions.assertTrue(this.service.isOnDuty(this.staff));
    }

    @Test
    void takingSomeoneElseOffDutySaysSoInTheMessage() {
        this.service.goOff(this.staff, "30m", true).join();

        Assertions.assertEquals(DutyMessage.Cause.OTHER, this.published.getFirst().cause());
    }

    @Test
    void comingBackEarlyEndsTheTimeOffAndASecondTimeSaysAlreadyOnDuty() {
        this.service.goOff(this.staff, "30m", false).join();
        this.published.clear();

        Assertions.assertEquals(new DutyResult.OnDuty(), this.service.goOn(this.staff).join());
        Assertions.assertEquals(List.of(new DutyMessage("lobby", this.staff, Optional.empty(),
                DutyMessage.Cause.SELF)), this.published);
        Assertions.assertTrue(this.service.isOnDuty(this.staff));
        Assertions.assertEquals(new DutyResult.AlreadyOnDuty(), this.service.goOn(this.staff).join());
        Assertions.assertEquals(1, this.published.size());
    }

    @Test
    void aLoadPicksUpWhoIsOffDutyIncludingAChangeThisServerNeverHeardAbout() {
        this.service.reloadOn(Runnable::run);
        Assertions.assertTrue(this.service.isOnDuty(this.staff));
        // Made on another server while Redis was down, so no message reached this one.
        new DutyStore(database).goOff(this.staff, NOW.plusSeconds(600));

        this.service.reloadOn(Runnable::run);

        Assertions.assertFalse(this.service.isOnDuty(this.staff));
    }
}
