package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.exceptions.PersistenceException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ResilienceMappersTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    @Test
    void aHoldIsReadBackAndATicketCanOnlyHaveOne() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketHoldMapper().insert(ticket, "LEAD", NOW, NOW.plusSeconds(600));

            TicketHoldEntity hold = session.ticketHoldMapper().selectByTicket(ticket).orElseThrow();
            Assertions.assertEquals(new TicketHoldEntity(ticket, "LEAD", NOW, NOW.plusSeconds(600), null), hold);
            Assertions.assertEquals(List.of(hold), session.ticketHoldMapper().selectAll());

            PersistenceException duplicate = Assertions.assertThrows(PersistenceException.class,
                    () -> session.ticketHoldMapper().insert(ticket, "OWNER", NOW, NOW));
            Assertions.assertInstanceOf(SQLIntegrityConstraintViolationException.class, duplicate.getCause());
        }
    }

    @Test
    void aHoldsNoticeTimeIsUpdatedAndTheHoldCanBeDeleted() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            long ticket = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketHoldMapper().insert(ticket, "OWNER", NOW, NOW.plusSeconds(600));

            Assertions.assertEquals(1, session.ticketHoldMapper().touchNotice(ticket, NOW.plusSeconds(60)));
            Assertions.assertEquals(NOW.plusSeconds(60),
                    session.ticketHoldMapper().selectByTicket(ticket).orElseThrow().lastNoticeTime());
            Assertions.assertEquals(1, session.ticketHoldMapper().delete(ticket));
            Assertions.assertEquals(0, session.ticketHoldMapper().delete(ticket));
            Assertions.assertTrue(session.ticketHoldMapper().selectByTicket(ticket).isEmpty());
        }
    }

    @Test
    void autoResumableSuspensionsAreThoseWhoseOwnerHandlesNothing() {
        UUID idle = UUID.randomUUID();
        UUID busy = UUID.randomUUID();
        UUID manual = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            long idleTicket = suspended(session, idle, "AUTO");
            suspended(session, busy, "AUTO");
            suspended(session, manual, "MANUAL");
            long other = TestTickets.insertWaiting(session, UUID.randomUUID(), "help");
            session.ticketHandlerMapper().insert(other, busy, "HELPER", NOW);

            Assertions.assertEquals(List.of(idleTicket), session.ticketSuspensionMapper().selectAutoResumable());
            Assertions.assertEquals(Optional.of("AUTO"), session.ticketSuspensionMapper().selectMode(idleTicket));
        }
    }

    @Test
    void anExpiredDutyRowIsDeletedOnlyOnce() {
        UUID staff = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.staffDutyMapper().upsert(staff, NOW);
            session.staffDutyMapper().upsert(staff, NOW.plusSeconds(60));
            Assertions.assertEquals(Optional.of(NOW.plusSeconds(60)), session.staffDutyMapper().selectOffUntil(staff));

            Assertions.assertEquals(List.of(), session.staffDutyMapper().selectExpired(NOW));
            Assertions.assertEquals(List.of(staff), session.staffDutyMapper().selectExpired(NOW.plusSeconds(60)));
            Assertions.assertEquals(0, session.staffDutyMapper().deleteIfExpired(staff, NOW));
            Assertions.assertEquals(1, session.staffDutyMapper().deleteIfExpired(staff, NOW.plusSeconds(60)));
            Assertions.assertEquals(0, session.staffDutyMapper().deleteIfExpired(staff, NOW.plusSeconds(60)));
            Assertions.assertTrue(session.staffDutyMapper().selectAll().isEmpty());
        }
    }

    private static long suspended(SqlSessionWrapper session, UUID owner, String mode) {
        long ticket = TestTickets.insertWaiting(session, owner, "help");
        session.ticketMapper().updateStage(ticket, List.of("WAITING"), "SUSPENDED");
        session.ticketSuspensionMapper().insert(ticket, mode, NOW);
        return ticket;
    }
}
