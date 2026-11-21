package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketHandlerMapperTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T11:00:00Z");

    @Test
    void theActiveLeadIsFoundFromBothSides() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketHandlerMapper().insert(ticket, staff, "LEAD", NOW);

            Assertions.assertEquals(Optional.of(staff), session.ticketHandlerMapper().selectActiveLeadOf(ticket));
            Assertions.assertEquals(Optional.of(ticket), session.ticketHandlerMapper().selectActiveLeadTicket(staff));
            Assertions.assertEquals(1, session.ticketHandlerMapper().selectActiveOf(ticket).size());
        }
    }

    @Test
    void closeAllEndsEveryActiveRowAndFreesTheLeadIndex() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long first = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            long second = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketHandlerMapper().insert(first, staff, "LEAD", NOW);

            Assertions.assertEquals(1, session.ticketHandlerMapper().closeAll(first, NOW.plusSeconds(60)));

            Assertions.assertEquals(Optional.empty(), session.ticketHandlerMapper().selectActiveLeadOf(first));
            Assertions.assertDoesNotThrow(() -> session.ticketHandlerMapper().insert(second, staff, "LEAD", NOW));
        }
    }
}
