package com.minecraftcitiesnetwork.tickers.config;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * What happens when a ticket's owner or lead disconnects.
 *
 * @param graceSeconds  how long they have to come back before the ticket returns to the queue
 * @param noticeSeconds how often the other party is told how long is left
 */
@ConfigSerializable
public record HoldSettings(
        @Setting("grace-seconds") long graceSeconds,
        @Setting("notice-seconds") long noticeSeconds
) {
    private static final long DEFAULT_GRACE_SECONDS = 600;
    private static final long DEFAULT_NOTICE_SECONDS = 60;

    /** The settings used when a settings file has no hold section at all. */
    public static final HoldSettings DEFAULTS = new HoldSettings(0, 0);

    public HoldSettings {
        // An absent primitive key deserialises to 0, so 0 means "use the default".
        if (graceSeconds <= 0) {
            graceSeconds = DEFAULT_GRACE_SECONDS;
        }
        if (noticeSeconds <= 0) {
            noticeSeconds = DEFAULT_NOTICE_SECONDS;
        }
    }
}
