package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.exceptions.PersistenceException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CollaborationMappersTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    @Test
    void aSecondReturnPointDoesNotReplaceTheFirst() {
        UUID staff = UUID.randomUUID();
        ReturnPointEntity first = new ReturnPointEntity(staff, "lobby", "world", 1.5, 64, -3.5, 90f, 10f, NOW);
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(1, session.returnPointMapper().insertIfAbsent(first));
            Assertions.assertEquals(0, session.returnPointMapper().insertIfAbsent(
                    new ReturnPointEntity(staff, "survival", "world_nether", 0, 0, 0, 0f, 0f, NOW.plusSeconds(5))));

            Assertions.assertEquals(Optional.of(first), session.returnPointMapper().select(staff));
            Assertions.assertEquals(1, session.returnPointMapper().delete(staff));
            Assertions.assertEquals(0, session.returnPointMapper().delete(staff));
            Assertions.assertTrue(session.returnPointMapper().select(staff).isEmpty());
        }
    }

    @Test
    void mentorshipIsDirectional() {
        UUID mentor = UUID.randomUUID();
        UUID mentee = UUID.randomUUID();
        MentorshipEntity mentorship = new MentorshipEntity(mentor, mentee, null, NOW);
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(1, session.mentorshipMapper().insertIfAbsent(mentorship));
            // Adding it again changes nothing.
            Assertions.assertEquals(0, session.mentorshipMapper().insertIfAbsent(mentorship));

            Assertions.assertTrue(session.mentorshipMapper().isMentorOf(mentor, mentee));
            Assertions.assertFalse(session.mentorshipMapper().isMentorOf(mentee, mentor));
            Assertions.assertEquals(List.of(mentorship), session.mentorshipMapper().selectAll());
            Assertions.assertEquals(1, session.mentorshipMapper().delete(mentor, mentee));
            Assertions.assertFalse(session.mentorshipMapper().isMentorOf(mentor, mentee));
        }
    }

    @Test
    void aStaffMemberCannotHelpTwiceOnTheSameTicketButMayAgainAfterLeaving() {
        UUID helper = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketHandlerMapper().insert(ticket, UUID.randomUUID(), "LEAD", NOW);
            session.ticketHandlerMapper().insert(ticket, helper, "HELPER", NOW);

            PersistenceException duplicate = Assertions.assertThrows(PersistenceException.class,
                    () -> session.ticketHandlerMapper().insert(ticket, helper, "HELPER", NOW));
            Assertions.assertInstanceOf(SQLIntegrityConstraintViolationException.class, duplicate.getCause());
            Assertions.assertEquals(List.of(ticket), session.ticketHandlerMapper().selectActiveHelping(helper));

            Assertions.assertEquals(1, session.ticketHandlerMapper().leave(ticket, helper, NOW.plusSeconds(60)));
            Assertions.assertEquals(0, session.ticketHandlerMapper().leave(ticket, helper, NOW.plusSeconds(61)));
            Assertions.assertEquals(List.of(), session.ticketHandlerMapper().selectActiveHelping(helper));
            session.ticketHandlerMapper().insert(ticket, helper, "HELPER", NOW.plusSeconds(120));
        }
    }
}
