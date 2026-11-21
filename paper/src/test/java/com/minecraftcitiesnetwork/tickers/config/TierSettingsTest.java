package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;

class TierSettingsTest {

    @Test
    void theShippedTiersAreHelperModeratorAdminLowestFirst() {
        TierSettings tiers = TestTiers.shipped();

        Assertions.assertEquals(List.of("helper", "moderator", "admin"),
                tiers.tiers().stream().map(Tier::id).toList());
        Assertions.assertEquals("tickers.tier.moderator", tiers.tier("moderator").orElseThrow().permission());
    }

    @Test
    void nextIsTheTierAboveAndTheTopTierHasNone() {
        TierSettings tiers = TestTiers.shipped();

        Assertions.assertEquals(Optional.of("moderator"), tiers.next("helper").map(Tier::id));
        Assertions.assertEquals(Optional.empty(), tiers.next("admin"));
        // A tier that was removed from the file has nothing above it.
        Assertions.assertEquals(Optional.empty(), tiers.next("gone"));
    }

    @Test
    void staffWithNoTierEscalateToTheLowestTier() {
        Assertions.assertEquals(Optional.of("helper"), TestTiers.shipped().above(Optional.empty()).map(Tier::id));
        Assertions.assertEquals(Optional.of("admin"),
                TestTiers.shipped().above(Optional.of("moderator")).map(Tier::id));
    }

    @Test
    void duplicateTierIdsAreRejected() {
        ConfigurateException thrown = Assertions.assertThrows(ConfigurateException.class, () -> TestTiers.read("""
                tiers:
                  - id: helper
                    name: Helper
                    permission: a
                  - id: helper
                    name: Helper again
                    permission: b
                """));
        Assertions.assertTrue(thrown.getMessage().contains("helper"), thrown.getMessage());
    }

    @Test
    void aTierWithoutAPermissionIsRejectedAndAMissingNameFallsBackToTheId() throws ConfigurateException {
        Assertions.assertThrows(ConfigurateException.class, () -> TestTiers.read("""
                tiers:
                  - id: helper
                    name: Helper
                """));
        Assertions.assertEquals("helper", TestTiers.read("""
                tiers:
                  - id: helper
                    permission: a
                """).tiers().getFirst().name());
    }

    @Test
    void aFileWithNoTiersMeansNoEscalation() throws ConfigurateException {
        TierSettings none = TestTiers.read("tiers: []");

        Assertions.assertTrue(none.tiers().isEmpty());
        Assertions.assertEquals(Optional.empty(), none.above(Optional.empty()));
    }
}
