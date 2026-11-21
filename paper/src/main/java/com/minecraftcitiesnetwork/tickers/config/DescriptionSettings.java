package com.minecraftcitiesnetwork.tickers.config;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** Limits on the description a player types. */
@ConfigSerializable
public record DescriptionSettings(
        @Setting("max-length") int maxLength,
        @Setting("max-lines") int maxLines
) {
    private static final int DEFAULT_MAX_LENGTH = 1000;
    private static final int DEFAULT_MAX_LINES = 8;

    public DescriptionSettings {
        // An absent primitive key deserialises to 0, so 0 means "use the default".
        if (maxLength <= 0) {
            maxLength = DEFAULT_MAX_LENGTH;
        }
        if (maxLines <= 0) {
            maxLines = DEFAULT_MAX_LINES;
        }
    }
}
