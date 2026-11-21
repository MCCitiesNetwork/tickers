package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.RejectResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketTransitionsCreditTest extends AbstractDatabaseTest {

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final AtomicReference<ShopSettings> shop = new AtomicReference<>(TestShops.shipped());
    private TicketTransitions transitions;
    private TicketTypes types;
    private final UUID staff = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        this.types = new TicketTypes(new DescriptionRules(this.settings));
        this.transitions = new TicketTransitions(database,
                Clock.fixed(Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC), this.settings, this.shop);
    }

    @Test
    void closingCreditsTheLeadAndEarnsOnePoint() {
        long id = open();
        this.transitions.claim(id, this.staff);

        FinishResult.Finished closed = Assertions.assertInstanceOf(FinishResult.Finished.class,
                this.transitions.close(this.staff));

        Assertions.assertEquals(List.of(this.staff), closed.credits().staff());
        Assertions.assertEquals(1, closed.credits().pointsEach());
        Assertions.assertEquals(Map.of(this.staff, 1L), closed.credits().balances());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(1, session.ticketCreditMapper().countKind(this.staff, "RESOLVED"));
            Assertions.assertEquals(Optional.of(1L), session.shopBalanceMapper().selectPoints(this.staff));
            PointLedgerEntity entry = session.pointLedgerMapper().selectByStaff(this.staff, 0, 10).getFirst();
            Assertions.assertEquals("EARN_RESOLVE", entry.kind());
            Assertions.assertEquals(id, entry.ticketId());
        }
        StageAgreement.assertConsistent(id);
    }

    @Test
    void rejectingCreditsTheRejecterAndEarnsOnePoint() {
        long id = open();

        RejectResult.Rejected rejected = Assertions.assertInstanceOf(RejectResult.Rejected.class,
                this.transitions.reject(id, this.staff, "Duplicate ticket"));

        Assertions.assertEquals(List.of(this.staff), rejected.credits().staff());
        Assertions.assertEquals(Map.of(this.staff, 1L), rejected.credits().balances());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(1, session.ticketCreditMapper().countKind(this.staff, "REJECTED"));
            Assertions.assertEquals(0, session.ticketCreditMapper().countKind(this.staff, "RESOLVED"));
            Assertions.assertEquals("EARN_REJECT",
                    session.pointLedgerMapper().selectByStaff(this.staff, 0, 10).getFirst().kind());
        }
    }

    @Test
    void aConsoleRejectionCreditsNobody() {
        long id = open();

        RejectResult.Rejected rejected = Assertions.assertInstanceOf(RejectResult.Rejected.class,
                this.transitions.reject(id, null, "Duplicate ticket"));

        Assertions.assertTrue(rejected.credits().staff().isEmpty());
        Assertions.assertTrue(rejected.credits().balances().isEmpty());
    }

    @Test
    void withTheShopOffCreditsAreWrittenButNoPointsAreEarned() {
        this.shop.set(new ShopSettings(false, 1, 1, List.of()));
        long id = open();
        this.transitions.claim(id, this.staff);

        FinishResult.Finished closed = Assertions.assertInstanceOf(FinishResult.Finished.class,
                this.transitions.close(this.staff));

        Assertions.assertEquals(List.of(this.staff), closed.credits().staff());
        Assertions.assertTrue(closed.credits().balances().isEmpty());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(1, session.ticketCreditMapper().countKind(this.staff, "RESOLVED"));
            Assertions.assertEquals(Optional.empty(), session.shopBalanceMapper().selectPoints(this.staff));
        }
    }

    @Test
    void droppingCreditsNobodyAndEarnsNothing() {
        long id = open();
        this.transitions.claim(id, this.staff);

        FinishResult.Finished dropped = Assertions.assertInstanceOf(FinishResult.Finished.class,
                this.transitions.drop(this.staff));

        Assertions.assertTrue(dropped.credits().staff().isEmpty());
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(0, session.ticketCreditMapper().countKind(this.staff, "RESOLVED"));
            Assertions.assertEquals(Optional.empty(), session.shopBalanceMapper().selectPoints(this.staff));
        }
    }

    @Test
    void pointsAddUpAcrossTickets() {
        for (int index = 0; index < 3; index++) {
            this.transitions.claim(open(), this.staff);
            this.transitions.close(this.staff);
        }

        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(Optional.of(3L), session.shopBalanceMapper().selectPoints(this.staff));
        }
    }

    private long open() {
        return ((OpenResult.Opened) this.transitions.open(this.types.help(), new HelpDetails(), UUID.randomUUID(),
                "question", "help me", "lobby", 0)).ticket().id();
    }
}
