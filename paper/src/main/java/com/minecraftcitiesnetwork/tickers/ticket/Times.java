package com.minecraftcitiesnetwork.tickers.ticket;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** How a moment is shown to players: day, month and time, in the configured time zone. */
public final class Times {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    private Times() {
    }

    public static @NotNull String format(@NotNull Instant instant, @NotNull ZoneId zone) {
        return FORMAT.format(instant.atZone(zone));
    }
}
