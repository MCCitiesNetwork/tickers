package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.name.ProfileNameResolver;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.LocalEventBus;
import com.minecraftcitiesnetwork.tickers.network.TicketEventMessage;
import com.minecraftcitiesnetwork.tickers.network.TicketEventType;
import com.minecraftcitiesnetwork.tickers.network.Whereabouts;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketServiceTest extends AbstractDatabaseTest {

    private final List<TicketEventMessage> published = new ArrayList<>();
    private final FakePresence presence = new FakePresence();
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private MutableClock clock;
    private TicketTypes types;
    private ProfileStore profiles;
    private TicketService service;

    @BeforeEach
    void setUp() {
        this.clock = new MutableClock(Instant.parse("2026-11-21T12:00:00Z"));
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.profiles = new ProfileStore(database);
        LocalEventBus bus = new LocalEventBus(Logger.getLogger("test"));
        bus.subscribe(this.published::add);
        this.service = new TicketService(new TicketTransitions(database, this.clock, this.settings,
                new AtomicReference<>(TestShops.shipped())), new TicketRepository(database),
                new ProfileNameResolver(this.profiles, Runnable::run, Logger.getLogger("test")), this.presence, bus, this.settings, "lobby",
                this.clock, Runnable::run, Logger.getLogger("test"));
    }

    @Test
    void openingPublishesOneOpenedEventWithTheWaitingCount() {
        UUID owner = UUID.randomUUID();

        OpenResult result = open(owner);

        Assertions.assertInstanceOf(OpenResult.Opened.class, result);
        Assertions.assertEquals(1, this.published.size());
        TicketEventMessage message = this.published.getFirst();
        Assertions.assertEquals(TicketEventType.OPENED, message.type());
        Assertions.assertEquals("lobby", message.originServer());
        Assertions.assertEquals(Optional.of("Steve"), message.actorName());
        Assertions.assertEquals(1, message.waitingCount());
    }

    @Test
    void aRefusedOpenPublishesNothing() {
        UUID owner = UUID.randomUUID();
        open(owner);
        this.published.clear();

        Assertions.assertInstanceOf(OpenResult.AlreadyOpen.class, open(owner));
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void openingIsRefusedWithoutStaffOnlyWhenTheSettingIsOnAndPresenceIsHealthy() {
        this.settings.set(TestSettings.with("block-without-staff", true));

        Assertions.assertInstanceOf(OpenResult.NoStaff.class, open(UUID.randomUUID()));

        this.presence.staffOnline(UUID.randomUUID(), "survival", true);
        Assertions.assertInstanceOf(OpenResult.Opened.class, open(UUID.randomUUID()));

        // With Redis down nobody reads as present, so the check is skipped rather than blocking everyone.
        FakePresence down = this.presence;
        down.gone(down.all().keySet().iterator().next());
        down.healthy = false;
        Assertions.assertInstanceOf(OpenResult.Opened.class, open(UUID.randomUUID()));
    }

    @Test
    void openingIsNotRefusedForWantOfStaffWhenPresenceCouldNotBeRead() {
        this.settings.set(TestSettings.with("block-without-staff", true));
        // Settled and healthy, but Redis refuses the read or it times out: that is not "nobody".
        this.presence.readable = false;

        Assertions.assertTrue(this.service.mayOpenWithoutStaff());
        Assertions.assertInstanceOf(OpenResult.Opened.class, open(UUID.randomUUID()));

        this.presence.readable = true;
        Assertions.assertFalse(this.service.mayOpenWithoutStaff());
        Assertions.assertInstanceOf(OpenResult.NoStaff.class, open(UUID.randomUUID()));
    }

    @Test
    void nextSkipsTicketsWhoseOwnerIsOffline() {
        UUID offlineOwner = UUID.randomUUID();
        UUID onlineOwner = UUID.randomUUID();
        open(offlineOwner);
        this.clock.advanceSeconds(1);
        long second = ((OpenResult.Opened) open(onlineOwner)).ticket().id();
        this.presence.online(onlineOwner, "survival");

        NextResult.Claimed claimed = Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());

        Assertions.assertEquals(second, claimed.ticket().id());
    }

    @Test
    void justAfterRedisComesBackNobodyIsTreatedAsOffline() {
        // Presence is readable again but still empty: no server has reported its players yet.
        this.presence.settled = false;
        this.settings.set(TestSettings.with("block-without-staff", true));
        UUID owner = UUID.randomUUID();

        Assertions.assertInstanceOf(OpenResult.Opened.class, open(owner));
        Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());
    }

    @Test
    void justAfterRedisComesBackNextTakesATicketWhoseOwnerIsKnownToBeOnlineFirst() {
        this.presence.settled = false;
        UUID notReportedYet = UUID.randomUUID();
        UUID reported = UUID.randomUUID();
        long first = ((OpenResult.Opened) open(notReportedYet)).ticket().id();
        this.clock.advanceSeconds(1);
        long second = ((OpenResult.Opened) open(reported)).ticket().id();
        this.presence.online(reported, "survival");

        NextResult.Claimed known = Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());
        NextResult.Claimed unknown = Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Other", Optional.empty()).join());

        Assertions.assertEquals(second, known.ticket().id());
        // Nobody is known to be online for it, but nobody is known to be offline either.
        Assertions.assertEquals(first, unknown.ticket().id());
    }

    @Test
    void nextWithNobodyOnlineIsNoneOnlineAndWithNoTicketsIsNoneWaiting() {
        Assertions.assertInstanceOf(NextResult.NoneWaiting.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());
        open(UUID.randomUUID());

        Assertions.assertInstanceOf(NextResult.NoneOnline.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());
    }

    @Test
    void nextNeverOffersAStaffMemberTheirOwnTicket() {
        UUID staff = UUID.randomUUID();
        open(staff);
        this.presence.online(staff, "lobby");

        Assertions.assertInstanceOf(NextResult.NoneOnline.class,
                this.service.next(staff, "Mod", Optional.empty()).join());
    }

    @Test
    void aWonClaimPublishesOneClaimedEventAndALostClaimPublishesNothing() {
        long id = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        this.published.clear();

        Assertions.assertInstanceOf(ClaimResult.Claimed.class, this.service.claim(id, UUID.randomUUID(), "Mod").join());
        Assertions.assertEquals(List.of(TicketEventType.CLAIMED), this.published.stream().map(TicketEventMessage::type).toList());
        Assertions.assertEquals(0, this.published.getFirst().waitingCount());

        this.published.clear();
        Assertions.assertInstanceOf(ClaimResult.AlreadyClaimed.class,
                this.service.claim(id, UUID.randomUUID(), "Other").join());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void selectFindsAPlayersWaitingTicketByNameWhateverTheCapitalisation() {
        UUID owner = UUID.randomUUID();
        this.profiles.upsert(new Profile(owner, "Steve", "lobby", this.clock.instant(), false, Optional.empty()));
        open(owner);

        Assertions.assertInstanceOf(SelectResult.Claimed.class,
                this.service.select(UUID.randomUUID(), "Mod", "sTEVE").join());
        Assertions.assertInstanceOf(SelectResult.UnknownPlayer.class,
                this.service.select(UUID.randomUUID(), "Mod", "Nobody").join());
        Assertions.assertInstanceOf(SelectResult.NotWaiting.class,
                this.service.select(UUID.randomUUID(), "Mod", "Steve").join());
    }

    @Test
    void aPlayersWaitingTicketIsFoundUntilItIsClaimed() {
        UUID owner = UUID.randomUUID();
        Assertions.assertTrue(this.service.waitingTicketOf(owner).join().isEmpty());
        long id = ((OpenResult.Opened) open(owner)).ticket().id();

        Assertions.assertEquals(Optional.of(id), this.service.waitingTicketOf(owner).join().map(ticket -> ticket.id()));

        this.service.claim(id, UUID.randomUUID(), "Mod").join();
        Assertions.assertTrue(this.service.waitingTicketOf(owner).join().isEmpty());
    }

    @Test
    void statusFollowsTheTicketThroughItsStages() {
        UUID owner = UUID.randomUUID();
        UUID staff = UUID.randomUUID();
        Assertions.assertInstanceOf(StatusResult.NoTicket.class, this.service.status(owner, false).join());
        Assertions.assertInstanceOf(StatusResult.StaffIdle.class, this.service.status(staff, true).join());
        long id = ((OpenResult.Opened) open(owner)).ticket().id();

        StatusResult.Waiting waiting = Assertions.assertInstanceOf(StatusResult.Waiting.class,
                this.service.status(owner, false).join());
        Assertions.assertEquals(1, waiting.position());

        this.service.claim(id, staff, "Mod").join();
        StatusResult.InProgress inProgress = Assertions.assertInstanceOf(StatusResult.InProgress.class,
                this.service.status(owner, false).join());
        Assertions.assertEquals(staff, inProgress.lead());
        Assertions.assertInstanceOf(StatusResult.StaffLeading.class, this.service.status(staff, true).join());
    }

    @Test
    void statsCountFinishedTodayInTheConfiguredZone() {
        this.settings.set(TestSettings.with("time-zone", "Australia/Sydney"));
        // 12:59 UTC is 23:59 in Sydney (UTC+11 in November): yesterday there once the clock passes 13:00 UTC.
        this.clock.set(Instant.parse("2026-11-21T12:59:00Z"));
        UUID owner = UUID.randomUUID();
        open(owner);
        this.service.cancel(owner, "Steve").join();
        open(UUID.randomUUID());

        this.clock.set(Instant.parse("2026-11-21T13:01:00Z"));
        StatsResult stats = this.service.stats().join();

        Assertions.assertEquals(1, stats.waiting());
        Assertions.assertEquals(0, stats.finishedToday());
        Assertions.assertEquals(1, stats.finishedAllTime());
        Assertions.assertEquals(0, stats.inProgress());
    }

    @Test
    void theQueuePageCarriesPositionsAndWhoIsOnline() {
        UUID online = UUID.randomUUID();
        open(UUID.randomUUID());
        this.clock.advanceSeconds(1);
        open(online);
        this.presence.online(online, "survival");

        QueuePage page = this.service.queue(1, Optional.empty(), Optional.empty()).join();

        Assertions.assertEquals(1, page.pages());
        Assertions.assertEquals(List.of(1, 2), page.entries().stream().map(QueueEntry::position).toList());
        Assertions.assertEquals(new Whereabouts.Absent(), page.entries().get(0).owner());
        Assertions.assertEquals(Optional.of("survival"), page.entries().get(1).ownerServer());
    }

    @Test
    void theQueuePageShowsNoOwnerAsOfflineUnlessPresenceReallySaysSo() {
        UUID reported = UUID.randomUUID();
        open(UUID.randomUUID());
        this.clock.advanceSeconds(1);
        open(reported);
        this.presence.online(reported, "survival");
        List<Whereabouts> notKnown = List.of(new Whereabouts.Unknown(), new Whereabouts.Unknown());

        // Just after Redis comes back: an owner who is listed is believed, one who is not may not be reported yet.
        this.presence.settled = false;
        Assertions.assertEquals(List.of(new Whereabouts.Unknown(), new Whereabouts.Present(FakePresence.entryOn("survival"))),
                owners(this.service.queue(1, Optional.empty(), Optional.empty()).join()));

        // Settled, but this read failed.
        this.presence.settled = true;
        this.presence.readable = false;
        Assertions.assertEquals(notKnown, owners(this.service.queue(1, Optional.empty(), Optional.empty()).join()));

        // Redis is down.
        this.presence.readable = true;
        this.presence.healthy = false;
        Assertions.assertEquals(notKnown, owners(this.service.queue(1, Optional.empty(), Optional.empty()).join()));
    }

    private static @NotNull List<Whereabouts> owners(@NotNull QueuePage page) {
        return page.entries().stream().map(QueueEntry::owner).toList();
    }

    @Test
    void nextPassesOverNobodyWhenPresenceCannotBeRead() {
        UUID first = UUID.randomUUID();
        long oldest = ((OpenResult.Opened) open(first)).ticket().id();
        this.clock.advanceSeconds(1);
        long newer = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        // Settled, and the read fails: nobody is known to be offline, so the queue is taken in order.
        this.presence.readable = false;

        NextResult.Claimed claimed = Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());
        this.presence.readable = true;
        this.presence.healthy = false;
        NextResult.Claimed whileDown = Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Other", Optional.empty()).join());

        Assertions.assertEquals(oldest, claimed.ticket().id());
        Assertions.assertEquals(newer, whileDown.ticket().id());
    }

    @Test
    void nextAsksAboutOnlyTheFirstBatchWhenPresenceCannotAnswerForAnyone() {
        // More waiting tickets than "next" looks at in one go.
        long oldest = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        for (int opened = 1; opened < 45; opened++) {
            this.clock.advanceSeconds(1);
            open(UUID.randomUUID());
        }
        this.presence.readable = false;
        int before = this.presence.reads.get();

        NextResult.Claimed claimed = Assertions.assertInstanceOf(NextResult.Claimed.class,
                this.service.next(UUID.randomUUID(), "Mod", Optional.empty()).join());

        // Each read may wait on a Redis timeout: the claim does not wait for the whole queue.
        Assertions.assertEquals(1, this.presence.reads.get() - before);
        Assertions.assertEquals(oldest, claimed.ticket().id());
    }

    @Test
    void nextStillNeverOffersAStaffMemberTheirOwnTicketWhenPresenceCannotBeRead() {
        UUID staff = UUID.randomUUID();
        open(staff);
        this.presence.readable = false;

        Assertions.assertInstanceOf(NextResult.NoneOnline.class,
                this.service.next(staff, "Mod", Optional.empty()).join());
    }

    @Test
    void closingPublishesClosedWithTheCreditedStaffThenPointsEarnedForEachOfThem() {
        UUID staff = UUID.randomUUID();
        long id = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        this.service.claim(id, staff, "Mod").join();
        this.published.clear();

        this.service.close(staff, "Mod").join();

        Assertions.assertEquals(List.of(TicketEventType.CLOSED, TicketEventType.POINTS_EARNED),
                this.published.stream().map(TicketEventMessage::type).toList());
        Assertions.assertEquals(staff.toString(), this.published.get(0).data().get(TicketEventMessage.CREDITED));
        TicketEventMessage earned = this.published.get(1);
        Assertions.assertEquals(staff.toString(), earned.data().get(TicketEventMessage.STAFF));
        Assertions.assertEquals("1", earned.data().get(TicketEventMessage.POINTS));
        Assertions.assertEquals("1", earned.data().get(TicketEventMessage.BALANCE));
    }

    @Test
    void droppingAndRejectingPublishTheirEvents() {
        UUID staff = UUID.randomUUID();
        long first = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        long second = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        this.service.claim(first, staff, "Mod").join();
        this.published.clear();

        Assertions.assertInstanceOf(FinishResult.Finished.class, this.service.drop(staff, "Mod").join());
        Assertions.assertInstanceOf(RejectResult.Rejected.class,
                this.service.reject(second, Optional.empty(), "Console", "Duplicate ticket").join());

        // The console rejected it, so nobody earned points for the rejection.
        Assertions.assertEquals(List.of(TicketEventType.DROPPED, TicketEventType.REJECTED),
                this.published.stream().map(TicketEventMessage::type).toList());
        Assertions.assertEquals("Duplicate ticket", this.published.get(1).data().get(TicketEventMessage.REASON));
        Assertions.assertEquals(TicketStage.FINISHED, this.published.get(1).ticket().stage());
    }

    @Test
    void claimingWhileYourOwnTicketWaitsPublishesItsSuspensionToo() {
        UUID staff = UUID.randomUUID();
        long own = ((OpenResult.Opened) open(staff)).ticket().id();
        long other = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        this.published.clear();

        this.service.claim(other, staff, "Mod").join();

        Assertions.assertEquals(List.of(TicketEventType.CLAIMED, TicketEventType.SUSPENDED),
                this.published.stream().map(TicketEventMessage::type).toList());
        TicketEventMessage suspended = this.published.get(1);
        Assertions.assertEquals(own, suspended.ticket().id());
        // Nobody chose this: the owner is told by the alert, so the event has no actor.
        Assertions.assertEquals(Optional.empty(), suspended.actor());
    }

    @Test
    void suspendingAndResumingByHandPublishWithTheOwnerAsActor() {
        UUID owner = UUID.randomUUID();
        open(UUID.randomUUID());
        open(owner);
        this.published.clear();

        Assertions.assertInstanceOf(SuspendResult.Suspended.class, this.service.suspend(owner, "Steve").join());
        ResumeResult resumed = this.service.resume(owner, "Steve").join();

        Assertions.assertEquals(2, ((ResumeResult.Resumed) resumed).position());
        Assertions.assertEquals(List.of(TicketEventType.SUSPENDED, TicketEventType.UNSUSPENDED),
                this.published.stream().map(TicketEventMessage::type).toList());
        Assertions.assertEquals(Optional.of(owner), this.published.getFirst().actor());
        Assertions.assertEquals("2", this.published.get(1).data().get(TicketEventMessage.POSITION));
    }

    @Test
    void aRefusedSuspendOrResumePublishesNothing() {
        UUID owner = UUID.randomUUID();

        Assertions.assertInstanceOf(SuspendResult.NothingToSuspend.class, this.service.suspend(owner, "Steve").join());
        Assertions.assertInstanceOf(ResumeResult.NothingToResume.class, this.service.resume(owner, "Steve").join());
        Assertions.assertTrue(this.published.isEmpty());
    }

    @Test
    void removingAPlayersTicketsPublishesOneEventEachNamingWhoWasReleased() {
        UUID owner = UUID.randomUUID();
        UUID staff = UUID.randomUUID();
        long id = ((OpenResult.Opened) open(owner)).ticket().id();
        this.service.claim(id, staff, "Mod").join();
        this.published.clear();

        List<RemovedTicket> removed = this.service.remove(owner, Optional.empty(), "Console").join();

        Assertions.assertEquals(1, removed.size());
        Assertions.assertEquals(1, this.published.size());
        TicketEventMessage message = this.published.getFirst();
        Assertions.assertEquals(TicketEventType.REMOVED, message.type());
        Assertions.assertEquals(List.of(staff), message.uuids(TicketEventMessage.RELEASED));
        Assertions.assertEquals(Optional.of("Console"), message.actorName());
        Assertions.assertTrue(this.service.remove(owner, Optional.empty(), "Console").join().isEmpty());
        Assertions.assertEquals(1, this.published.size());
    }

    @Test
    void statusOfATicketOnHoldSaysWhoIsAwayAndTheMinutesLeftRoundedUp() {
        UUID owner = UUID.randomUUID();
        UUID staff = UUID.randomUUID();
        long id = ((OpenResult.Opened) open(owner)).ticket().id();
        this.service.claim(id, staff, "Mod").join();
        new TicketTransitions(database, this.clock, this.settings, new AtomicReference<>(TestShops.shipped()))
                .hold(id, HoldParty.LEAD, this.clock.instant().plusSeconds(600));
        this.clock.advanceSeconds(119);

        StatusResult status = this.service.status(owner, false).join();

        StatusResult.OnHold onHold = Assertions.assertInstanceOf(StatusResult.OnHold.class, status);
        Assertions.assertEquals(HoldParty.LEAD, onHold.party());
        Assertions.assertEquals(9, onHold.minutesLeft());
    }

    @Test
    void closingOrDroppingATicketNamesItsHelpersSoTheyStopHandlingWhereverTheyAre() {
        UUID staff = UUID.randomUUID();
        UUID helper = UUID.randomUUID();
        TicketTransitions transitions = new TicketTransitions(database, this.clock, this.settings,
                new AtomicReference<>(TestShops.shipped()));
        long id = ((OpenResult.Opened) open(UUID.randomUUID())).ticket().id();
        this.service.claim(id, staff, "Mod").join();
        transitions.joinAsHelper(id, helper, true);
        this.published.clear();

        this.service.close(staff, "Mod").join();

        TicketEventMessage closed = this.published.stream()
                .filter(message -> message.type() == TicketEventType.CLOSED).findFirst().orElseThrow();
        Assertions.assertEquals(List.of(helper), closed.uuids(TicketEventMessage.RELEASED));
    }

    @Test
    void statusOfASuspendedTicketSaysSo() {
        UUID owner = UUID.randomUUID();
        open(owner);
        this.service.suspend(owner, "Steve").join();

        Assertions.assertInstanceOf(StatusResult.Suspended.class, this.service.status(owner, false).join());
    }

    private @NotNull OpenResult open(@NotNull UUID owner) {
        return this.service.open(this.types.help(), new HelpDetails(), "help me", owner, "question", "Steve").join();
    }

    /** A clock tests can move. */
    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(@NotNull Instant now) {
            this.now = now;
        }

        void set(@NotNull Instant instant) {
            this.now = instant;
        }

        void advanceSeconds(long seconds) {
            this.now = this.now.plusSeconds(seconds);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return this.now;
        }
    }
}
