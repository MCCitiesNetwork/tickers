package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.network.AbstractRedisTest;
import com.minecraftcitiesnetwork.tickers.network.AwayTracker;
import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.LocalEventBus;
import com.minecraftcitiesnetwork.tickers.network.RedisConnection;
import com.minecraftcitiesnetwork.tickers.network.TicketEventMessage;
import com.minecraftcitiesnetwork.tickers.network.TicketEventType;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.DutyStore;
import com.minecraftcitiesnetwork.tickers.storage.StageAgreement;
import com.minecraftcitiesnetwork.tickers.storage.SweepStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NetworkSweeperTest extends AbstractDatabaseTest {

    private static final Instant START = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final MovableClock clock = new MovableClock(START);
    private final FakePresence presence = new FakePresence();
    private final List<TicketEventMessage> published = new CopyOnWriteArrayList<>();
    private final List<DutyMessage> duty = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final UUID owner = UUID.randomUUID();
    private final UUID lead = UUID.randomUUID();
    private RedisConnection redis;
    private TicketTransitions transitions;
    private TicketRepository repository;
    private TicketTypes types;
    private LocalEventBus bus;

    @BeforeEach
    void setUp() {
        this.redis = new RedisConnection(AbstractRedisTest.settings("lobby"), this.executor, Logger.getLogger("test"));
        this.redis.client().flushAll();
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.transitions = new TicketTransitions(database, this.clock, this.settings,
                new AtomicReference<>(TestShops.shipped()));
        this.repository = new TicketRepository(database);
        this.bus = new LocalEventBus(Logger.getLogger("test"));
        this.bus.subscribe(this.published::add);
        this.bus.subscribeDuty(this.duty::add);
    }

    @AfterEach
    void tearDown() {
        this.redis.close();
        this.executor.shutdownNow();
    }

    private @NotNull NetworkSweeper sweeper(@NotNull String serverId) {
        return new NetworkSweeper(this.transitions, new SweepStore(database), new DutyStore(database), this.presence,
                new AwayTracker(this.redis), this.bus, this.settings, serverId, this.clock, Logger.getLogger("test"));
    }

    private long claimedTicket() {
        long id = ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), this.owner,
                "question", "help me", "lobby", 0)).ticket().id();
        this.transitions.claim(id, this.lead);
        return id;
    }

    private @NotNull List<TicketEventType> types() {
        return this.published.stream().map(TicketEventMessage::type).toList();
    }

    @Test
    void aSweepIsNotQueuedWhileOneIsStillWaitingOrRunning() {
        List<Runnable> queued = new ArrayList<>();
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweepOn(queued::add);
        sweeper.sweepOn(queued::add);
        sweeper.sweepOn(queued::add);

        Assertions.assertEquals(1, queued.size());
    }

    @Test
    void theNextSweepIsQueuedOnceTheLastOneHasFinished() {
        long id = claimedTicket();
        this.presence.online(this.owner, "lobby");
        List<Runnable> queued = new ArrayList<>();
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweepOn(queued::add);
        queued.removeFirst().run();
        this.clock.advance(15);
        sweeper.sweepOn(queued::add);
        Assertions.assertEquals(1, queued.size());
        queued.removeFirst().run();

        Assertions.assertEquals(List.of(TicketEventType.HELD), types());
        Assertions.assertEquals(TicketStage.ON_HOLD, this.repository.byId(id).orElseThrow().stage());
    }

    @Test
    void aLeadWhoStaysAwayIsHeldAfterTheDebounceAndRequeuedAfterTheGrace() {
        long id = claimedTicket();
        this.presence.online(this.owner, "lobby");
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweep();
        Assertions.assertEquals(List.of(), types());
        this.clock.advance(14);
        sweeper.sweep();
        Assertions.assertEquals(List.of(), types());

        this.clock.advance(1);
        sweeper.sweep();
        Assertions.assertEquals(List.of(TicketEventType.HELD), types());
        Assertions.assertEquals("LEAD", this.published.getFirst().data().get(TicketEventMessage.PARTY));
        Assertions.assertEquals(TicketStage.ON_HOLD, this.repository.byId(id).orElseThrow().stage());

        this.clock.advance(600);
        sweeper.sweep();
        Assertions.assertEquals(List.of(TicketEventType.HELD, TicketEventType.REQUEUED), types());
        TicketEventMessage requeued = this.published.get(1);
        Assertions.assertEquals("1", requeued.data().get(TicketEventMessage.POSITION));
        Assertions.assertEquals(this.lead.toString(), requeued.data().get(TicketEventMessage.RELEASED));
        Assertions.assertEquals(TicketStage.WAITING, this.repository.byId(id).orElseThrow().stage());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aLeadWhoComesBackDuringTheGraceResumesTheTicket() {
        long id = claimedTicket();
        this.presence.online(this.owner, "lobby");
        NetworkSweeper sweeper = sweeper("lobby");
        sweeper.sweep();
        this.clock.advance(15);
        sweeper.sweep();

        this.presence.staffOnline(this.lead, "survival", true);
        this.clock.advance(30);
        sweeper.sweep();

        Assertions.assertEquals(List.of(TicketEventType.HELD, TicketEventType.RESUMED), types());
        Assertions.assertEquals(TicketStage.IN_PROGRESS, this.repository.byId(id).orElseThrow().stage());
        StageAgreement.assertConsistent(id);
    }

    @Test
    void aShortAbsenceLikeAServerSwitchNeverHoldsTheTicket() {
        claimedTicket();
        this.presence.online(this.owner, "lobby");
        NetworkSweeper sweeper = sweeper("lobby");
        sweeper.sweep();
        this.clock.advance(5);
        this.presence.staffOnline(this.lead, "survival", true);
        sweeper.sweep();
        // Gone again later: the clock must start afresh, not count from the first absence.
        this.presence.gone(this.lead);
        this.clock.advance(12);
        sweeper.sweep();
        this.clock.advance(5);
        sweeper.sweep();

        Assertions.assertEquals(List.of(), types());
    }

    @Test
    void twoServersSweepingTogetherHoldATicketOnce() throws Exception {
        claimedTicket();
        this.presence.online(this.owner, "lobby");
        NetworkSweeper lobby = sweeper("lobby");
        NetworkSweeper survival = sweeper("survival");
        lobby.sweep();
        this.clock.advance(15);

        Future<?> first = this.executor.submit(lobby::sweep);
        Future<?> second = this.executor.submit(survival::sweep);
        first.get();
        second.get();

        Assertions.assertEquals(List.of(TicketEventType.HELD), types());
    }

    @Test
    void aReminderIsSentOncePerIntervalEvenWithTwoServers() throws Exception {
        claimedTicket();
        this.presence.online(this.owner, "lobby");
        NetworkSweeper lobby = sweeper("lobby");
        NetworkSweeper survival = sweeper("survival");
        lobby.sweep();
        this.clock.advance(15);
        lobby.sweep();
        this.published.clear();

        this.clock.advance(60);
        Future<?> first = this.executor.submit(lobby::sweep);
        Future<?> second = this.executor.submit(survival::sweep);
        first.get();
        second.get();
        this.clock.advance(30);
        lobby.sweep();

        Assertions.assertEquals(List.of(TicketEventType.HELD_REMINDER), types());
    }

    @Test
    void whilePresenceCannotBeReadNothingIsHeld() {
        claimedTicket();
        this.presence.healthy = false;
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweep();
        this.clock.advance(3600);
        sweeper.sweep();

        Assertions.assertEquals(List.of(), types());
    }

    @Test
    void aReadThatFailsOnASettledServerPutsNobodyTowardsAHold() {
        long id = claimedTicket();
        this.presence.online(this.owner, "lobby");
        this.presence.staffOnline(this.lead, "lobby", true);
        NetworkSweeper sweeper = sweeper("lobby");
        // Settled and healthy, but Redis refuses the read or it times out.
        this.presence.readable = false;

        sweeper.sweep();
        this.clock.advance(3600);
        sweeper.sweep();
        Assertions.assertEquals(List.of(), types());

        // Nobody's absence was counted from the reads that failed: the lead's starts only now.
        this.presence.readable = true;
        this.presence.gone(this.lead);
        sweeper.sweep();
        this.clock.advance(14);
        sweeper.sweep();
        Assertions.assertEquals(List.of(), types());
        Assertions.assertEquals(TicketStage.IN_PROGRESS, this.repository.byId(id).orElseThrow().stage());

        this.clock.advance(1);
        sweeper.sweep();
        Assertions.assertEquals(List.of(TicketEventType.HELD), types());
    }

    @Test
    void whilePresenceHasOnlyJustComeBackNothingIsHeld() {
        claimedTicket();
        this.presence.settled = false;
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweep();
        this.clock.advance(3600);
        sweeper.sweep();

        Assertions.assertEquals(List.of(), types());
    }

    @Test
    void timeOffDutyThatHasRunOutIsEndedOnce() {
        UUID staff = UUID.randomUUID();
        new DutyStore(database).goOff(staff, START.plusSeconds(60));
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweep();
        Assertions.assertTrue(this.duty.isEmpty());
        this.clock.advance(60);
        sweeper.sweep();
        sweeper.sweep();

        Assertions.assertEquals(1, this.duty.size());
        Assertions.assertEquals(staff, this.duty.getFirst().staff());
        Assertions.assertTrue(this.duty.getFirst().offUntil().isEmpty());
        Assertions.assertEquals(DutyMessage.Cause.EXPIRED, this.duty.getFirst().cause());
    }

    @Test
    void anAutomaticallySuspendedTicketGoesBackInTheQueueOnceItsOwnerIsFree() {
        UUID staff = UUID.randomUUID();
        long own = ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), staff, "question",
                "my own", "lobby", 0)).ticket().id();
        long other = claimedTicketFor(staff);
        this.presence.online(this.owner, "lobby");
        this.presence.staffOnline(staff, "lobby", true);
        NetworkSweeper sweeper = sweeper("lobby");

        sweeper.sweep();
        Assertions.assertEquals(List.of(), types());
        this.transitions.close(staff);
        sweeper.sweep();

        Assertions.assertEquals(List.of(TicketEventType.UNSUSPENDED), types());
        Assertions.assertEquals(own, this.published.getFirst().ticket().id());
        Assertions.assertEquals(TicketStage.WAITING, this.repository.byId(own).orElseThrow().stage());
        StageAgreement.assertConsistent(own);
        StageAgreement.assertConsistent(other);
    }

    private long claimedTicketFor(@NotNull UUID staff) {
        long id = ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), this.owner,
                "question", "help me", "lobby", 0)).ticket().id();
        this.transitions.claim(id, staff);
        return id;
    }

    /** A clock tests can move forward. */
    private static final class MovableClock extends Clock {

        private volatile Instant now;

        MovableClock(@NotNull Instant now) {
            this.now = now;
        }

        void advance(long seconds) {
            this.now = this.now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return this.now;
        }
    }
}
