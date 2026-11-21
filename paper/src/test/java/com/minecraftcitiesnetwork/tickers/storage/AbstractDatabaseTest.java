package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.config.DatabaseSettings;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.mariadb.MariaDBContainer;

/** One MariaDB container for the whole run, migrated once, every table emptied before each test. */
public abstract class AbstractDatabaseTest {

    private static final String ROOT_PASSWORD = "rootpass";

    /** Children first. Each piece adds its tables here. */
    private static final List<String> TABLES = List.of("TranscriptLine", "ChatReturn", "Mentorship", "ReturnPoint", "TicketHold", "TicketSuspension", "StaffDuty", "TicketHandler", "TicketResolution",
            "TicketReport",
            "TicketCredit", "StatsReset", "ShopBalance", "PointLedger", "Ticket", "Cooldown",
            "PlayerProfile");

    @SuppressWarnings("resource")
    protected static final MariaDBContainer CONTAINER = new MariaDBContainer("mariadb:11.7")
            .withEnv("MARIADB_ROOT_PASSWORD", ROOT_PASSWORD);

    static {
        CONTAINER.start();
    }

    protected static MariaDatabase database;
    private static volatile boolean migrated;

    @BeforeAll
    static void initDatabase() throws SQLException {
        if (database == null) {
            // MariaDatabase prepends "jdbc:", so the settings url has it stripped.
            String url = CONTAINER.getJdbcUrl().substring("jdbc:".length());
            database = new MariaDatabase(new DatabaseSettings(url, "root", ROOT_PASSWORD), Logger.getLogger("test"));
        }
        if (!migrated) {
            database.migrate();
            migrated = true;
        }
    }

    @BeforeEach
    void truncateTables() throws SQLException {
        try (Connection connection = connection(); Statement statement = connection.createStatement()) {
            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String table : TABLES) {
                statement.execute("TRUNCATE TABLE " + table);
            }
            statement.execute("SET FOREIGN_KEY_CHECKS = 1");
        }
    }

    protected static @NotNull Connection connection() throws SQLException {
        return DriverManager.getConnection(CONTAINER.getJdbcUrl(), "root", ROOT_PASSWORD);
    }
}
