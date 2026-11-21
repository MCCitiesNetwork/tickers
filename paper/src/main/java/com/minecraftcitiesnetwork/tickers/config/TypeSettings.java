package com.minecraftcitiesnetwork.tickers.config;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** Settings of one ticket type. */
@ConfigSerializable
public record TypeSettings(
        @Setting("cooldown-seconds") long cooldownSeconds
) {
    public TypeSettings {
        cooldownSeconds = Math.max(0, cooldownSeconds);
    }
}
