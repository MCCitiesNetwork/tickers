package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import java.util.Optional;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;

/** Works out which staff tier someone is in from the permissions they hold. */
public final class TierResolver {

    private TierResolver() {
    }

    /** The highest tier whose permission they hold; empty when they hold none. */
    public static @NotNull Optional<Tier> tierOf(@NotNull TierSettings tiers, @NotNull Predicate<String> hasPermission) {
        return tiers.tiers().reversed().stream().filter(tier -> hasPermission.test(tier.permission())).findFirst();
    }
}
