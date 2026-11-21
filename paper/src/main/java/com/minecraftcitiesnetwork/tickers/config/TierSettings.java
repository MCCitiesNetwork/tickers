package com.minecraftcitiesnetwork.tickers.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * tiers.yml. The tiers are invented by the server owner, so the file is read by hand. Reloadable.
 *
 * @param tiers lowest first: a ticket is escalated to the tier after its handler's
 */
public record TierSettings(@NotNull List<Tier> tiers) {

    public TierSettings {
        tiers = List.copyOf(tiers);
    }

    public @NotNull Optional<Tier> tier(@NotNull String id) {
        return this.tiers.stream().filter(tier -> tier.id().equals(id)).findFirst();
    }

    /** The tier one step up; empty for the top tier, and for an id the file no longer has. */
    public @NotNull Optional<Tier> next(@NotNull String tierId) {
        for (int index = 0; index < this.tiers.size() - 1; index++) {
            if (this.tiers.get(index).id().equals(tierId)) {
                return Optional.of(this.tiers.get(index + 1));
            }
        }
        return Optional.empty();
    }

    /** The tier a ticket goes to when escalated by staff of this tier. Staff with no tier escalate to the lowest. */
    public @NotNull Optional<Tier> above(@NotNull Optional<String> tierId) {
        if (tierId.isEmpty()) {
            return this.tiers.stream().findFirst();
        }
        return next(tierId.get());
    }

    /** @throws ConfigurateException naming the first tier that is missing something or repeated */
    public static @NotNull TierSettings read(@NotNull ConfigurationNode root) throws ConfigurateException {
        List<Tier> tiers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ConfigurationNode node : root.node("tiers").childrenList()) {
            String id = node.node("id").getString();
            if (id == null || id.isBlank()) {
                throw new ConfigurateException("tiers.yml: a tier has no id");
            }
            if (!seen.add(id)) {
                throw new ConfigurateException("tiers.yml: the tier id " + id + " is used twice");
            }
            String permission = node.node("permission").getString();
            if (permission == null || permission.isBlank()) {
                throw new ConfigurateException("tiers.yml: tier " + id + " has no permission");
            }
            tiers.add(new Tier(id, node.node("name").getString(id), permission));
        }
        return new TierSettings(tiers);
    }
}
