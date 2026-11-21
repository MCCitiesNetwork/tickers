package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A ReturnPoint row: where a staff member was before they went to a ticket's owner. */
record ReturnPointEntity(@NotNull UUID staffUuid, @NotNull String server, @NotNull String worldName, double x,
                         double y, double z, float yaw, float pitch, @NotNull Instant createdTime) {
}
