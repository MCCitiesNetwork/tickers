package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CreditMappersTest extends AbstractDatabaseTest {

    private static final Instant TEN = Instant.parse("2026-11-21T10:00:00Z");
    private static final Instant ELEVEN = Instant.parse("2026-11-21T11:00:00Z");
    private static final Instant TWELVE = Instant.parse("2026-11-21T12:00:00Z");

    @Test
    void countsIgnoreCreditsBeforeAReset() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            credit(session, staff, "RESOLVED", TEN, 3);
            Assertions.assertEquals(3, session.ticketCreditMapper().countKind(staff, "RESOLVED"));

            session.statsResetMapper().upsert(staff, ELEVEN, null);
            credit(session, staff, "REJECTED", TWELVE, 1);

            Assertions.assertEquals(0, session.ticketCreditMapper().countKind(staff, "RESOLVED"));
            Assertions.assertEquals(1, session.ticketCreditMapper().countKind(staff, "REJECTED"));
        }
    }

    @Test
    void theStaffCreditedWithATicketAreListed() {
        UUID lead = UUID.randomUUID();
        UUID helper = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketCreditMapper().insert(ticket, lead, "LEAD", "RESOLVED", TEN);
            session.ticketCreditMapper().insert(ticket, helper, "HELPER", "RESOLVED", TEN);

            Assertions.assertEquals(2, session.ticketCreditMapper().selectStaff(ticket).size());
            Assertions.assertTrue(session.ticketCreditMapper().selectStaff(ticket).containsAll(List.of(lead, helper)));
        }
    }

    @Test
    void theLeaderboardOrdersByTotalThenByResolved() {
        UUID most = UUID.randomUUID();
        UUID resolver = UUID.randomUUID();
        UUID rejecter = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            credit(session, most, "RESOLVED", TEN, 3);
            credit(session, resolver, "RESOLVED", TEN, 2);
            credit(session, rejecter, "RESOLVED", TEN, 1);
            credit(session, rejecter, "REJECTED", TEN, 1);

            List<StaffCountsEntity> board = session.ticketCreditMapper().leaderboard(10);

            // resolver and rejecter both total 2; the one with more resolved tickets ranks higher.
            Assertions.assertEquals(List.of(most, resolver, rejecter), board.stream().map(StaffCountsEntity::staffUuid).toList());
            Assertions.assertEquals(new StaffCountsEntity(rejecter, 1, 1), board.get(2));
            Assertions.assertEquals(2, session.ticketCreditMapper().leaderboard(2).size());
        }
    }

    @Test
    void theLeaderboardLeavesOutCreditsBeforeAReset() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            credit(session, staff, "RESOLVED", TEN, 2);
            session.statsResetMapper().upsert(staff, ELEVEN, UUID.randomUUID());

            Assertions.assertTrue(session.ticketCreditMapper().leaderboard(10).isEmpty());
        }
    }

    private static void credit(SqlSessionWrapper session, UUID staff, String kind, Instant when, int times) {
        for (int index = 0; index < times; index++) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketCreditMapper().insert(ticket, staff, "LEAD", kind, when);
        }
    }
}
