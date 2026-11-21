package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Optional;
import java.util.TimeZone;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Servers on one network may run in different time zones. A time one server stores must mean the
 * same moment to every other, so times are stored in UTC whatever the JVM's own zone is.
 */
class TimeZoneTest extends AbstractDatabaseTest {

    private static final Instant TEN_UTC = Instant.parse("2026-11-21T10:00:00Z");

    private TimeZone original;

    @BeforeEach
    void rememberZone() {
        this.original = TimeZone.getDefault();
    }

    @AfterEach
    void restoreZone() {
        TimeZone.setDefault(this.original);
    }

    @Test
    void aTimeIsStoredInUtcWhateverTheServersZone() throws SQLException {
        UUID player = UUID.randomUUID();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Singapore"));
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.cooldownMapper().upsert(player, "help", TEN_UTC);
        }

        try (Connection connection = connection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT CAST(expiresTime AS CHAR) FROM Cooldown")) {
            Assertions.assertTrue(result.next());
            Assertions.assertEquals("2026-11-21 10:00:00", result.getString(1));
        }
    }

    @Test
    void aTimeWrittenByAServerInOneZoneIsReadAsTheSameMomentInAnother() {
        UUID player = UUID.randomUUID();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Singapore"));
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.cooldownMapper().upsert(player, "help", TEN_UTC);
        }

        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(Optional.of(TEN_UTC), session.cooldownMapper().selectExpiry(player, "help"));
        }
    }
}
