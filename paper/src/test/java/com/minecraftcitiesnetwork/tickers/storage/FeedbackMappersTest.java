package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class FeedbackMappersTest extends AbstractDatabaseTest {

    private static final Instant TEN = Instant.parse("2026-11-21T10:00:00Z");
    private static final Instant ELEVEN = Instant.parse("2026-11-21T11:00:00Z");
    private static final Instant TWELVE = Instant.parse("2026-11-21T12:00:00Z");

    @Test
    void creditCountsIgnoreRatingsBeforeAReset() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            for (int index = 0; index < 3; index++) {
                long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
                session.ticketCreditMapper().insert(ticket, staff, "LEAD");
                session.ticketCreditMapper().rate(ticket, "UP", TEN);
            }
            Assertions.assertEquals(3, session.ticketCreditMapper().countRated(staff, "UP"));

            session.statsResetMapper().upsert(staff, ELEVEN, null);
            long later = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketCreditMapper().insert(later, staff, "LEAD");
            session.ticketCreditMapper().rate(later, "DOWN", TWELVE);

            Assertions.assertEquals(0, session.ticketCreditMapper().countRated(staff, "UP"));
            Assertions.assertEquals(1, session.ticketCreditMapper().countRated(staff, "DOWN"));
        }
    }

    @Test
    void anUnratedCreditCountsForNothing() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketCreditMapper().insert(ticket, staff, "LEAD");
            session.ticketCreditMapper().rate(ticket, null, TEN);

            Assertions.assertEquals(0, session.ticketCreditMapper().countRated(staff, "UP"));
            Assertions.assertEquals(0, session.ticketCreditMapper().countRated(staff, "DOWN"));
            Assertions.assertEquals(List.of(staff), session.ticketCreditMapper().selectStaff(ticket));
        }
    }

    @Test
    void theLeaderboardOrdersByThumbsUpThenBySatisfaction() {
        UUID best = UUID.randomUUID();
        UUID cleaner = UUID.randomUUID();
        UUID mixed = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            rate(session, best, "UP", "UP", "UP");
            rate(session, cleaner, "UP", "UP");
            rate(session, mixed, "UP", "UP", "DOWN");

            List<StaffCountsEntity> board = session.ticketCreditMapper().leaderboard(10);

            Assertions.assertEquals(List.of(best, cleaner, mixed), board.stream().map(StaffCountsEntity::staffUuid).toList());
            Assertions.assertEquals(new StaffCountsEntity(mixed, 2, 1), board.get(2));
            Assertions.assertEquals(2, session.ticketCreditMapper().leaderboard(2).size());
        }
    }

    @Test
    void duePromptsAreAwaitingFeedbackTicketsOfTheseOwnersNotPromptedRecently() {
        UUID due = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long dueTicket = awaiting(session, due);
            long recentTicket = awaiting(session, recent);
            awaiting(session, elsewhere);
            session.ticketFeedbackMapper().touchPrompt(recentTicket, TWELVE);

            List<DuePromptEntity> prompts = session.ticketFeedbackMapper().selectDue(List.of(due, recent), ELEVEN);

            Assertions.assertEquals(List.of(new DuePromptEntity(dueTicket, due)), prompts);
        }
    }

    private static long awaiting(SqlSessionWrapper session, UUID owner) {
        long ticket = TestTickets.insertWaiting(session, owner, "help");
        session.ticketMapper().updateStage(ticket, List.of("WAITING"), "AWAITING_FEEDBACK");
        session.ticketFeedbackMapper().insert(ticket, TEN, UUID.randomUUID());
        return ticket;
    }

    private static void rate(SqlSessionWrapper session, UUID staff, String... ratings) {
        for (String rating : ratings) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketCreditMapper().insert(ticket, staff, "LEAD");
            session.ticketCreditMapper().rate(ticket, rating, TEN);
        }
    }
}
