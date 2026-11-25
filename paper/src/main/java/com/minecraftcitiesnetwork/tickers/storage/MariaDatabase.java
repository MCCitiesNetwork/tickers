package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.config.DatabaseSettings;
import java.io.Closeable;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.session.TransactionIsolationLevel;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.apache.ibatis.type.JdbcType;
import org.jetbrains.annotations.NotNull;

/** The MariaDB pool, the MyBatis session factory and the schema migration. */
public final class MariaDatabase implements Closeable {

    private static final int PING_AFTER_IDLE_MILLIS = 600_000;
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    /** Longer than any query the plugin runs, migrations included. */
    private static final int SOCKET_TIMEOUT_MILLIS = 30_000;

    private final PooledDataSource dataSource;
    private final SqlSessionFactory sessionFactory;
    private final Logger logger;

    public MariaDatabase(@NotNull DatabaseSettings settings, @NotNull Logger logger) {
        this.logger = logger;
        this.dataSource = new PooledDataSource("org.mariadb.jdbc.Driver", jdbcUrl(settings.url()),
                settings.username(), settings.password());
        this.dataSource.setPoolPingEnabled(true);
        this.dataSource.setPoolPingQuery("SELECT 1");
        this.dataSource.setPoolPingConnectionsNotUsedFor(PING_AFTER_IDLE_MILLIS);
        Environment environment = new Environment("production", new JdbcTransactionFactory(), this.dataSource);
        Configuration configuration = new Configuration(environment);
        // The handler must be registered before any mapper: MyBatis has no built-in UUID handler.
        configuration.getTypeHandlerRegistry().register(UUID.class, UUIDAsBin16Handler.class);
        configuration.getTypeHandlerRegistry().register(UUID.class, JdbcType.OTHER, UUIDAsBin16Handler.class);
        // Replaces MyBatis's own Instant handler, which stores times in the JVM's zone, not UTC.
        configuration.getTypeHandlerRegistry().register(Instant.class, UtcInstantTypeHandler.class);
        configuration.addMapper(MariaTicketMapper.class);
        configuration.addMapper(MariaTicketHandlerMapper.class);
        configuration.addMapper(MariaTicketResolutionMapper.class);
        configuration.addMapper(MariaTicketReportMapper.class);
        configuration.addMapper(MariaCooldownMapper.class);
        configuration.addMapper(MariaPlayerProfileMapper.class);
        configuration.addMapper(MariaTicketCreditMapper.class);
        configuration.addMapper(MariaStatsResetMapper.class);
        configuration.addMapper(MariaShopBalanceMapper.class);
        configuration.addMapper(MariaPointLedgerMapper.class);
        configuration.addMapper(MariaTicketHoldMapper.class);
        configuration.addMapper(MariaTicketSuspensionMapper.class);
        configuration.addMapper(MariaStaffDutyMapper.class);
        configuration.addMapper(MariaMentorshipMapper.class);
        configuration.addMapper(MariaReturnPointMapper.class);
        configuration.addMapper(MariaTranscriptLineMapper.class);
        configuration.addMapper(MariaChatReturnMapper.class);
        this.sessionFactory = new SqlSessionFactoryBuilder().build(configuration);
    }

    /**
     * The driver's url, with a limit on how long it waits to connect and for an answer unless the
     * operator set their own. The driver's default is to wait for an answer for ever, so a database
     * host that stops responding would hold a thread, and everything queued behind it, until the
     * operating system gave up on the connection.
     */
    static @NotNull String jdbcUrl(@NotNull String url) {
        StringBuilder withTimeouts = new StringBuilder("jdbc:").append(url);
        for (String timeout : List.of("connectTimeout=" + CONNECT_TIMEOUT_MILLIS,
                "socketTimeout=" + SOCKET_TIMEOUT_MILLIS)) {
            String name = timeout.substring(0, timeout.indexOf('=') + 1);
            if (!url.contains("?" + name) && !url.contains("&" + name)) {
                withTimeouts.append(withTimeouts.indexOf("?") < 0 ? '?' : '&').append(timeout);
            }
        }
        return withTimeouts.toString();
    }

    /** Brings the schema to the plugin's version. Must run before anything reads the database. */
    public void migrate() throws SQLException {
        new TickersSchemaMigrator().migrate(this.dataSource, Path.of("sql/migrations"),
                TickersSchemaMigrator.MIGRATIONS, getClass().getClassLoader(), this.logger);
    }

    /**
     * A session for a write of more than one statement: nothing is kept without commit().
     *
     * <p>It runs at READ COMMITTED on purpose. Every stage change is a conditional update whose
     * row count decides a race, so the update must see what another server has just committed.
     * Under MariaDB's default snapshot isolation, a transaction that read first and then updated a
     * row changed in the meantime fails with "Record has changed since last read" rather than
     * matching no rows.
     */
    public @NotNull SqlSessionWrapper openSession() {
        return new MariaSqlSession(this.sessionFactory.openSession(TransactionIsolationLevel.READ_COMMITTED));
    }

    public @NotNull SqlSessionWrapper openSession(boolean autoCommit) {
        return new MariaSqlSession(this.sessionFactory.openSession(autoCommit));
    }

    public @NotNull DataSource dataSource() {
        return this.dataSource;
    }

    @Override
    public void close() {
        this.dataSource.forceCloseAll();
    }
}
