package com.minecraftcitiesnetwork.tickers.ticket;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** How moments and lengths of time are shown to players. */
public final class Times {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    private Times() {
    }

    /** A moment as day, month and time, in the given time zone. */
    public static @NotNull String format(@NotNull Instant instant, @NotNull ZoneId zone) {
        return FORMAT.format(instant.atZone(zone));
    }

    /**
     * A length of time in its two largest units, such as {@code 1h 30m} or {@code 2d 3h}. It is
     * rounded up to the minute, and never shows less than one.
     */
    public static @NotNull String duration(@NotNull Duration duration) {
        long minutes = Math.max(1, (duration.toSeconds() + 59) / 60);
        long days = minutes / (24 * 60);
        long hours = minutes / 60 % 24;
        long rest = minutes % 60;
        if (days > 0) {
            return hours > 0 ? days + "d " + hours + "h" : days + "d";
        }
        if (hours > 0) {
            return rest > 0 ? hours + "h " + rest + "m" : hours + "h";
        }
        return rest + "m";
    }
}
