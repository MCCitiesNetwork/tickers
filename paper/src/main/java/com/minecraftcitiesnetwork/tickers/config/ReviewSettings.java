package com.minecraftcitiesnetwork.tickers.config;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** How owners are asked to rate a closed ticket. */
@ConfigSerializable
public record ReviewSettings(
        @Setting("reminder-seconds") long reminderSeconds
) {
    private static final long DEFAULT_REMINDER_SECONDS = 60;

    public ReviewSettings {
        // An absent primitive key deserialises to 0, so 0 means "use the default".
        if (reminderSeconds <= 0) {
            reminderSeconds = DEFAULT_REMINDER_SECONDS;
        }
    }
}
