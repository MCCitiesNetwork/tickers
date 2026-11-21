package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Checks the schema's own guarantees with raw JDBC, so no mapper can hide a missing constraint. */
class SchemaInvariantTest extends AbstractDatabaseTest {

    private static final UUID OWNER = UUID.randomUUID();

    @Test
    void twoOpenTicketsWithTheSameLimitKeyAreRejected() throws SQLException {
        insertTicket("help:" + OWNER, "WAITING");

        Assertions.assertThrows(SQLIntegrityConstraintViolationException.class,
                () -> insertTicket("help:" + OWNER, "WAITING"));
    }

    @Test
    void aFinishedTicketFreesItsLimitKey() throws SQLException {
        insertTicket("help:" + OWNER, "FINISHED");

        Assertions.assertDoesNotThrow(() -> insertTicket("help:" + OWNER, "WAITING"));
    }

    @Test
    void ticketsWithNoLimitKeyNeverClash() throws SQLException {
        insertTicket(null, "WAITING");

        Assertions.assertDoesNotThrow(() -> insertTicket(null, "WAITING"));
    }

    @Test
    void aStaffMemberCannotLeadTwoTicketsAtOnce() throws SQLException {
        UUID staff = UUID.randomUUID();
        long first = insertTicket(null, "IN_PROGRESS");
        long second = insertTicket(null, "IN_PROGRESS");
        insertHandler(first, staff, "LEAD");

        Assertions.assertThrows(SQLIntegrityConstraintViolationException.class,
                () -> insertHandler(second, staff, "LEAD"));
    }

    @Test
    void aTicketCannotHaveTwoLeadsAtOnce() throws SQLException {
        long ticket = insertTicket(null, "IN_PROGRESS");
        insertHandler(ticket, UUID.randomUUID(), "LEAD");

        Assertions.assertThrows(SQLIntegrityConstraintViolationException.class,
                () -> insertHandler(ticket, UUID.randomUUID(), "LEAD"));
    }

    @Test
    void aStaffMemberMayLeadOneTicketAndHelpOnAnother() throws SQLException {
        UUID staff = UUID.randomUUID();
        long first = insertTicket(null, "IN_PROGRESS");
        long second = insertTicket(null, "IN_PROGRESS");
        insertHandler(first, staff, "LEAD");

        Assertions.assertDoesNotThrow(() -> insertHandler(second, staff, "HELPER"));
    }

    @Test
    void aRejectedResolutionWithoutAReasonViolatesTheCheck() throws SQLException {
        long ticket = insertTicket(null, "FINISHED");

        Assertions.assertThrows(SQLException.class, () -> execute(
                "INSERT INTO TicketResolution (ticketId, outcome, finishedTime) VALUES (" + ticket
                        + ", 'REJECTED', NOW())"));
    }

    @Test
    void theSchemaVersionTableIsNamespacedAndAtVersionOne() throws SQLException {
        try (Connection connection = connection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT MAX(version) FROM tickers_schema_version")) {
            Assertions.assertTrue(result.next());
            Assertions.assertTrue(result.getInt(1) >= 1);
        }
    }

    private static long insertTicket(@Nullable String limitKey, @NotNull String stage) throws SQLException {
        String sql = "INSERT INTO Ticket (type, category, ownerUuid, description, originServer, openedTime, limitKey, stage)"
                + " VALUES ('help', 'question', ?, '', 'lobby', NOW(), ?, ?)";
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, OWNER.toString());
            statement.setString(2, limitKey);
            statement.setString(3, stage);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private static void insertHandler(long ticketId, @NotNull UUID staff, @NotNull String role) throws SQLException {
        String sql = "INSERT INTO TicketHandler (ticketId, staffUuid, role, joinedTime) VALUES (?, ?, ?, NOW())";
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, ticketId);
            statement.setString(2, staff.toString());
            statement.setString(3, role);
            statement.executeUpdate();
        }
    }

    private static void execute(@NotNull String sql) throws SQLException {
        try (Connection connection = connection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
