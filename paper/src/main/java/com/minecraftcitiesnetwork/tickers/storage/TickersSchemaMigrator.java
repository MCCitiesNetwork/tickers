package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.pluginInfrastructure.sql.MigrationStep;
import com.minecraftcitiesnetwork.pluginInfrastructure.sql.SchemaMigrator;
import java.util.List;
import org.jetbrains.annotations.NotNull;

public final class TickersSchemaMigrator extends SchemaMigrator {

    /** Adding a migration means adding the V*.sql file and a step here. The list is not discovered. */
    public static final List<MigrationStep> MIGRATIONS = List.of(
            new MigrationStep(1, "core", "V1__core.sql"),
            new MigrationStep(2, "stats and shop", "V2__stats_and_shop.sql"),
            new MigrationStep(3, "resilience", "V3__resilience.sql"),
            new MigrationStep(4, "collaboration", "V4__collaboration.sql"),
            new MigrationStep(5, "ticket chat", "V5__ticket_chat.sql")
    );

    @Override
    protected @NotNull String bootstrapDdl() {
        return """
                CREATE TABLE IF NOT EXISTS tickers_schema_version (
                    version INT PRIMARY KEY,
                    description VARCHAR(255) NOT NULL,
                    applied_at DATETIME NOT NULL DEFAULT NOW()
                )
                """;
    }

    @Override
    protected @NotNull String selectVersion() {
        return "SELECT COALESCE(MAX(version), 0) FROM tickers_schema_version";
    }

    @Override
    protected @NotNull String insertVersion() {
        return "INSERT INTO tickers_schema_version (version, description) VALUES (?, ?)";
    }
}
