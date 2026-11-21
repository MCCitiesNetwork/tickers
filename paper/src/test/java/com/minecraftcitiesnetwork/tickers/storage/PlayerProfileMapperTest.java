package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlayerProfileMapperTest extends AbstractDatabaseTest {

    private static final Instant SEEN = Instant.parse("2026-11-21T09:00:00Z");

    @Test
    void aProfileIsFoundByItsLowerCasedNameAfterARename() {
        UUID player = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.playerProfileMapper().upsert(new PlayerProfileEntity(player, "Steve", "steve", "lobby", SEEN, false, null));
            session.playerProfileMapper().upsert(new PlayerProfileEntity(player, "Alex", "alex", "survival", SEEN, true, "helper"));

            PlayerProfileEntity found = session.playerProfileMapper().selectByNameLower("alex").orElseThrow();
            Assertions.assertEquals(new PlayerProfileEntity(player, "Alex", "alex", "survival", SEEN, true, "helper"), found);
            Assertions.assertTrue(session.playerProfileMapper().selectByNameLower("steve").isEmpty());
        }
    }

    @Test
    void severalProfilesAreReadInOneQuery() {
        UUID known = UUID.randomUUID();
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.playerProfileMapper().upsert(new PlayerProfileEntity(known, "Steve", "steve", "lobby", SEEN, false, null));

            List<PlayerProfileEntity> found = session.playerProfileMapper().selectByUuids(List.of(known, UUID.randomUUID()));
            Assertions.assertEquals(List.of(known), found.stream().map(PlayerProfileEntity::playerUuid).toList());
        }
    }
}
