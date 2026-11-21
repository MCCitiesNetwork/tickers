package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ShopMappersTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");

    @Test
    void pointsAddUpFromNothing() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(Optional.empty(), session.shopBalanceMapper().selectPoints(staff));

            session.shopBalanceMapper().add(staff, 1);
            session.shopBalanceMapper().add(staff, 2);

            Assertions.assertEquals(Optional.of(3L), session.shopBalanceMapper().selectPoints(staff));
        }
    }

    @Test
    void aDebitLargerThanTheBalanceChangesNothingAndOneAtTheBalanceEmptiesIt() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.shopBalanceMapper().add(staff, 2);

            Assertions.assertEquals(0, session.shopBalanceMapper().debit(staff, 3));
            Assertions.assertEquals(Optional.of(2L), session.shopBalanceMapper().selectPoints(staff));
            Assertions.assertEquals(1, session.shopBalanceMapper().debit(staff, 2));
            Assertions.assertEquals(Optional.of(0L), session.shopBalanceMapper().selectPoints(staff));
            Assertions.assertEquals(0, session.shopBalanceMapper().debit(UUID.randomUUID(), 1));
        }
    }

    @Test
    void theBalanceCheckConstraintRejectsANegativeBalance() throws SQLException {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.shopBalanceMapper().add(staff, 1);
        }
        try (Connection connection = connection(); Statement statement = connection.createStatement()) {
            Assertions.assertThrows(SQLException.class,
                    () -> statement.executeUpdate("UPDATE ShopBalance SET points = -1"));
        }
    }

    @Test
    void theLedgerIsReadNewestFirstAndPurchasesOnTheirOwn() {
        UUID staff = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.pointLedgerMapper().insert(staff, 1, "EARN_RESOLVE", ticket, null, null, null, NOW);
            session.pointLedgerMapper().insert(staff, -3, "PURCHASE", null, "cookie", null, null, NOW.plusSeconds(60));
            session.pointLedgerMapper().insert(staff, 5, "ADJUST", null, null, admin, "bonus", NOW.plusSeconds(120));

            List<PointLedgerEntity> log = session.pointLedgerMapper().selectByStaff(staff, 0, 10);
            Assertions.assertEquals(List.of("ADJUST", "PURCHASE", "EARN_RESOLVE"), log.stream().map(PointLedgerEntity::kind).toList());
            Assertions.assertEquals("bonus", log.getFirst().note());
            Assertions.assertEquals(admin, log.getFirst().actorUuid());
            Assertions.assertEquals(ticket, log.getLast().ticketId());
            Assertions.assertEquals(List.of("cookie"),
                    session.pointLedgerMapper().selectPurchases(0, 10).stream().map(PointLedgerEntity::rewardId).toList());
        }
    }
}
