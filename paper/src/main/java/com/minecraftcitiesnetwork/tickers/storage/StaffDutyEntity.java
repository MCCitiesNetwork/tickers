package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A StaffDuty row: a staff member who is off duty, and until when. */
record StaffDutyEntity(@NotNull UUID staffUuid, @NotNull Instant offUntil) {
}
