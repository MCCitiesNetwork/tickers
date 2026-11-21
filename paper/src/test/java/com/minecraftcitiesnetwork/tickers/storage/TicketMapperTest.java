package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketMapperTest extends AbstractDatabaseTest {

    @Test
    void anInsertedTicketIsReadBackWithItsGeneratedId() {
        UUID owner = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long id = TestTickets.insertWaiting(session, owner, "help");

            TicketEntity read = session.ticketMapper().selectById(id).orElseThrow();
            Assertions.assertTrue(id > 0);
            Assertions.assertEquals(new TicketEntity(id, "help", "question", owner, "help me", "lobby",
                    Instant.parse("2026-11-21T10:00:00Z"), null, "WAITING"), read);
        }
    }

    @Test
    void anUnknownIdIsEmpty() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(Optional.empty(), session.ticketMapper().selectById(404));
        }
    }

    @Test
    void aConditionalStageUpdateFromTheWrongStageChangesNothing() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            long id = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");

            Assertions.assertEquals(0, session.ticketMapper().updateStage(id, List.of("IN_PROGRESS"), "FINISHED"));
            Assertions.assertEquals(1, session.ticketMapper().updateStage(id, List.of("WAITING", "SUSPENDED"), "FINISHED"));
        }
    }

    @Test
    void aClaimantCannotClaimTheirOwnTicket() {
        UUID owner = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long id = TestTickets.insertWaiting(session, owner, "help");

            Assertions.assertEquals(0, session.ticketMapper().claim(id, owner));
            Assertions.assertEquals(1, session.ticketMapper().claim(id, UUID.randomUUID()));
            Assertions.assertEquals("IN_PROGRESS", session.ticketMapper().selectById(id).orElseThrow().stage());
        }
    }

    @Test
    void positionCountsWaitingAndSuspendedTicketsOpenedEarlier() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            long first = TestTickets.insertWaiting(session, UUID.randomUUID(), "help", Instant.parse("2026-11-21T10:00:00Z"));
            long second = TestTickets.insertWaiting(session, UUID.randomUUID(), "help", Instant.parse("2026-11-21T10:01:00Z"));
            long third = TestTickets.insertWaiting(session, UUID.randomUUID(), "help", Instant.parse("2026-11-21T10:01:00Z"));
            session.ticketMapper().updateStage(first, List.of("WAITING"), "SUSPENDED");

            Assertions.assertEquals(1, session.ticketMapper().positionOf(first));
            Assertions.assertEquals(2, session.ticketMapper().positionOf(second));
            // Same second: the lower id is ahead.
            Assertions.assertEquals(3, session.ticketMapper().positionOf(third));
        }
    }

    @Test
    void theQueueIsOrderedByOpenedTimeAndFilteredByCategoryAndType() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            long later = TestTickets.insertWaiting(session, UUID.randomUUID(), "help", Instant.parse("2026-11-21T10:05:00Z"));
            long earlier = TestTickets.insertWaiting(session, UUID.randomUUID(), "report", Instant.parse("2026-11-21T10:00:00Z"));
            List<String> queue = List.of("WAITING", "SUSPENDED");

            List<TicketEntity> all = session.ticketMapper().selectQueue(queue, null, null, 0, 10);
            Assertions.assertEquals(List.of(earlier, later), all.stream().map(TicketEntity::id).toList());
            Assertions.assertEquals(List.of(later),
                    session.ticketMapper().selectQueue(queue, null, "help", 0, 10).stream().map(TicketEntity::id).toList());
            Assertions.assertEquals(0, session.ticketMapper().selectQueue(queue, "exploit", null, 0, 10).size());
            Assertions.assertEquals(2, session.ticketMapper().countQueue(queue, null, null));
            Assertions.assertEquals(1, session.ticketMapper().selectQueue(queue, null, null, 1, 10).size());
        }
    }

    @Test
    void anOpenTicketIsFoundByOwnerAndTypeUntilItIsFinished() {
        UUID owner = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long id = TestTickets.insertWaiting(session, owner, "help");

            Assertions.assertEquals(id, session.ticketMapper().selectOpenByOwnerAndType(owner, "help").orElseThrow().id());
            Assertions.assertTrue(session.ticketMapper().selectOpenByOwnerAndType(owner, "report").isEmpty());
            session.ticketMapper().updateStage(id, List.of("WAITING"), "FINISHED");
            Assertions.assertTrue(session.ticketMapper().selectOpenByOwnerAndType(owner, "help").isEmpty());
        }
    }
}
