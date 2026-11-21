package com.minecraftcitiesnetwork.tickers.stats;

import com.minecraftcitiesnetwork.tickers.api.TicketOutcome;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.SqlSessionWrapper;
import com.minecraftcitiesnetwork.tickers.storage.StatsStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StatsServiceTest extends AbstractDatabaseTest {

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final AtomicReference<ShopSettings> shop = new AtomicReference<>(TestShops.shipped());
    private final TickingClock clock = new TickingClock(Instant.parse("2026-11-21T12:00:00Z"));
    private TicketTransitions transitions;
    private TicketTypes types;
    private StatsService stats;

    @BeforeEach
    void setUp() {
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.transitions = new TicketTransitions(database, this.clock, this.settings, this.shop);
        this.stats = new StatsService(new StatsStore(database), this.settings, this.clock, Runnable::run,
                Logger.getLogger("test"));
    }

    @Test
    void aStaffMembersStatsCountResolvedAndRejectedTickets() {
        UUID staff = UUID.randomUUID();
        resolve(staff);
        resolve(staff);
        reject(staff);

        StaffStats result = this.stats.staffStats(staff).join();

        Assertions.assertEquals(new StaffStats(staff, 2, 1), result);
        Assertions.assertEquals(3, result.total());
        UUID nobody = UUID.randomUUID();
        Assertions.assertEquals(new StaffStats(nobody, 0, 0), this.stats.staffStats(nobody).join());
    }

    @Test
    void theLeaderboardOrdersByTotalThenByResolved() {
        UUID most = UUID.randomUUID();
        UUID resolver = UUID.randomUUID();
        UUID rejecter = UUID.randomUUID();
        resolve(most);
        resolve(most);
        resolve(most);
        resolve(resolver);
        resolve(resolver);
        resolve(rejecter);
        reject(rejecter);

        List<StaffStats> board = this.stats.leaderboard(10).join();

        Assertions.assertEquals(List.of(most, resolver, rejecter), board.stream().map(StaffStats::staff).toList());
        Assertions.assertEquals(1, this.stats.leaderboard(1).join().size());
    }

    @Test
    void aResetZeroesStatsButKeepsHistoryAndPoints() {
        UUID staff = UUID.randomUUID();
        resolve(staff);
        this.clock.tick();

        this.stats.reset(staff, Optional.empty()).join();
        this.clock.tick();

        Assertions.assertEquals(0, this.stats.staffStats(staff).join().total());
        Assertions.assertEquals(1, this.stats.history(1).join().entries().size());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(Optional.of(1L), session.shopBalanceMapper().selectPoints(staff));
        }
        // Work after the reset counts again.
        resolve(staff);
        Assertions.assertEquals(1, this.stats.staffStats(staff).join().resolved());
    }

    @Test
    void historyListsFinishedTicketsNewestFirstWithTheirHandlersAndReason() {
        UUID resolver = UUID.randomUUID();
        UUID rejecter = UUID.randomUUID();
        long resolved = resolve(resolver);
        this.clock.tick();
        long rejected = reject(rejecter);
        open();

        HistoryPage page = this.stats.history(1).join();

        Assertions.assertEquals(List.of(rejected, resolved), page.entries().stream().map(entry -> entry.ticket().id()).toList());
        HistoryEntry newest = page.entries().get(0);
        Assertions.assertEquals(TicketOutcome.REJECTED, newest.outcome());
        Assertions.assertEquals(Optional.of("Duplicate ticket"), newest.rejectReason());
        Assertions.assertEquals(Optional.of(rejecter), newest.finishedBy());
        HistoryEntry oldest = page.entries().get(1);
        Assertions.assertEquals(TicketOutcome.RESOLVED, oldest.outcome());
        Assertions.assertEquals(List.of(resolver), oldest.handlers());
        Assertions.assertEquals(Optional.empty(), oldest.rejectReason());
        Assertions.assertEquals(1, page.page());
        Assertions.assertEquals(1, page.pages());
    }

    @Test
    void oneFinishedTicketIsFoundByItsIdAndAnOpenOneIsNot() {
        UUID staff = UUID.randomUUID();
        long resolved = resolve(staff);
        long stillOpen = open();

        HistoryEntry entry = this.stats.entry(resolved).join().orElseThrow();

        Assertions.assertEquals(TicketOutcome.RESOLVED, entry.outcome());
        Assertions.assertEquals(List.of(staff), entry.handlers());
        Assertions.assertTrue(this.stats.entry(stillOpen).join().isEmpty());
        Assertions.assertTrue(this.stats.entry(404).join().isEmpty());
    }

    @Test
    void anEmptyHistoryIsOneEmptyPage() {
        HistoryPage page = this.stats.history(5).join();

        Assertions.assertTrue(page.entries().isEmpty());
        Assertions.assertEquals(1, page.page());
        Assertions.assertEquals(1, page.pages());
    }

    private long open() {
        return ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), UUID.randomUUID(),
                "question", "help me", "lobby", 0)).ticket().id();
    }

    private long resolve(@NotNull UUID staff) {
        long id = open();
        this.transitions.claim(id, staff);
        this.transitions.close(staff);
        return id;
    }

    private long reject(@NotNull UUID staff) {
        long id = open();
        this.transitions.reject(id, staff, "Duplicate ticket");
        return id;
    }

    /** A clock that moves only when told to, a second at a time. */
    private static final class TickingClock extends Clock {

        private Instant now;

        TickingClock(@NotNull Instant now) {
            this.now = now;
        }

        void tick() {
            this.now = this.now.plusSeconds(1);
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
