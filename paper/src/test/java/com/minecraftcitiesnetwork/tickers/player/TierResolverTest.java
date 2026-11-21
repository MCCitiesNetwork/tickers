package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.config.TestTiers;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TierResolverTest {

    @Test
    void theHighestHeldTierWins() {
        Set<String> held = Set.of("tickers.tier.helper", "tickers.tier.moderator");

        Assertions.assertEquals(Optional.of("moderator"),
                TierResolver.tierOf(TestTiers.shipped(), held::contains).map(Tier::id));
    }

    @Test
    void holdingNoTierPermissionMeansNoTier() {
        Assertions.assertEquals(Optional.empty(), TierResolver.tierOf(TestTiers.shipped(), permission -> false));
    }
}
