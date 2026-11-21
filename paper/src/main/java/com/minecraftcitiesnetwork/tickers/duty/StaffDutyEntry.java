package com.minecraftcitiesnetwork.tickers.duty;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A staff member who is off duty, and when they are due back. */
public record StaffDutyEntry(@NotNull UUID staff, @NotNull Instant until) {
}
