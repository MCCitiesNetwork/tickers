package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CooldownMapperTest extends AbstractDatabaseTest {

    @Test
    void anUpsertReplacesTheExpiry() {
        UUID player = UUID.randomUUID();
        Instant first = Instant.parse("2026-11-21T10:00:00Z");
        Instant second = Instant.parse("2026-11-21T10:05:00Z");
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.cooldownMapper().upsert(player, "help", first);
            session.cooldownMapper().upsert(player, "help", second);

            Assertions.assertEquals(Optional.of(second), session.cooldownMapper().selectExpiry(player, "help"));
        }
    }

    @Test
    void cooldownsAreSeparatePerKind() {
        UUID player = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.cooldownMapper().upsert(player, "help", Instant.parse("2026-11-21T10:00:00Z"));

            Assertions.assertEquals(Optional.empty(), session.cooldownMapper().selectExpiry(player, "report"));
        }
    }
}
