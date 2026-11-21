package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Checks the invariant the schema cannot enforce: a ticket's stage and the rows in its stage
 * tables agree. Each piece extends this as it adds stage tables.
 */
public final class StageAgreement {

    private StageAgreement() {
    }

    public static void assertConsistent(long ticketId) {
        try (Connection connection = AbstractDatabaseTest.connection(); Statement statement = connection.createStatement()) {
            String stage = single(statement, "SELECT stage FROM Ticket WHERE id = " + ticketId);
            int resolutions = Integer.parseInt(single(statement,
                    "SELECT COUNT(*) FROM TicketResolution WHERE ticketId = " + ticketId));
            int activeHandlers = Integer.parseInt(single(statement,
                    "SELECT COUNT(*) FROM TicketHandler WHERE ticketId = " + ticketId + " AND leftTime IS NULL"));
            int activeLeads = Integer.parseInt(single(statement,
                    "SELECT COUNT(*) FROM TicketHandler WHERE ticketId = " + ticketId
                            + " AND leftTime IS NULL AND role = 'LEAD'"));

            int holds = Integer.parseInt(single(statement,
                    "SELECT COUNT(*) FROM TicketHold WHERE ticketId = " + ticketId));
            int suspensions = Integer.parseInt(single(statement,
                    "SELECT COUNT(*) FROM TicketSuspension WHERE ticketId = " + ticketId));
            Assertions.assertEquals("ON_HOLD".equals(stage) ? 1 : 0, holds,
                    "a hold row must exist exactly while the ticket is on hold (stage " + stage + ")");
            Assertions.assertEquals("SUSPENDED".equals(stage) ? 1 : 0, suspensions,
                    "a suspension row must exist exactly while the ticket is suspended (stage " + stage + ")");

            Assertions.assertEquals("FINISHED".equals(stage) ? 1 : 0, resolutions,
                    "a resolution row must exist exactly when the ticket is finished (stage " + stage + ")");
            boolean handled = "IN_PROGRESS".equals(stage) || "ON_HOLD".equals(stage);
            Assertions.assertEquals(handled ? 1 : 0, activeLeads,
                    "exactly one active lead while handled, none otherwise (stage " + stage + ")");
            if (!handled) {
                Assertions.assertEquals(0, activeHandlers, "no active handlers outside handling (stage " + stage + ")");
            }
        } catch (SQLException ex) {
            throw new AssertionError(ex);
        }
    }

    private static @NotNull String single(@NotNull Statement statement, @NotNull String sql) throws SQLException {
        try (ResultSet result = statement.executeQuery(sql)) {
            Assertions.assertTrue(result.next(), "no row for: " + sql);
            return result.getString(1);
        }
    }
}
