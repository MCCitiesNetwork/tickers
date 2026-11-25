package com.minecraftcitiesnetwork.tickers.name;

import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.config.DatabaseSettings;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.MariaDatabase;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProfileNameResolverTest extends AbstractDatabaseTest {

    private static final Instant SEEN = Instant.parse("2026-11-21T09:00:00Z");

    private ProfileStore profiles;
    private ProfileNameResolver resolver;
    private final RecordingLog log = new RecordingLog();

    @BeforeEach
    void setUp() {
        this.profiles = new ProfileStore(database);
        this.resolver = new ProfileNameResolver(this.profiles, Runnable::run, this.log.logger());
    }

    @Test
    void aNameIsResolvedWhateverItsCapitalisation() {
        UUID steve = UUID.randomUUID();
        this.profiles.upsert(new Profile(steve, "Steve", "lobby", SEEN, false, Optional.empty()));

        Assertions.assertEquals(Optional.of(steve), this.resolver.uuidOf("sTEVE").join());
    }

    @Test
    void aLookupThatFailsIsLoggedAndItsFutureFails() {
        // The right server with the wrong password: every query fails.
        String url = CONTAINER.getJdbcUrl().substring("jdbc:".length());
        try (MariaDatabase unreachable = new MariaDatabase(new DatabaseSettings(url, "root", "wrong"),
                Logger.getLogger("test"))) {
            ProfileNameResolver broken = new ProfileNameResolver(new ProfileStore(unreachable), Runnable::run,
                    this.log.logger());

            Assertions.assertTrue(broken.namesOf(List.of(UUID.randomUUID())).isCompletedExceptionally());
            Assertions.assertTrue(broken.uuidOf("Steve").isCompletedExceptionally());
        }

        Assertions.assertEquals(List.of(Level.SEVERE, Level.SEVERE), this.log.levels());
        Assertions.assertTrue(this.log.records().getFirst().getMessage().startsWith("Could not look up players' names."));
        Assertions.assertTrue(this.log.records().get(1).getMessage().startsWith("Could not look up a player by name."));
    }

    @Test
    void aNameNobodyHasIsEmpty() {
        Assertions.assertEquals(Optional.empty(), this.resolver.uuidOf("Nobody").join());
    }

    @Test
    void namesOfGivesTheCurrentNameAndEmptyForAnUnknownPlayer() {
        UUID known = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        this.profiles.upsert(new Profile(known, "Steve", "lobby", SEEN, false, Optional.empty()));
        this.profiles.upsert(new Profile(known, "Alex", "lobby", SEEN, true, Optional.of("helper")));

        Map<UUID, Optional<String>> names = this.resolver.namesOf(List.of(known, unknown)).join();

        Assertions.assertEquals(Map.of(known, Optional.of("Alex"), unknown, Optional.empty()), names);
    }

    @Test
    void namesOfNobodyIsAnEmptyMapWithoutAQuery() {
        Assertions.assertEquals(Map.of(), this.resolver.namesOf(List.of()).join());
    }
}
