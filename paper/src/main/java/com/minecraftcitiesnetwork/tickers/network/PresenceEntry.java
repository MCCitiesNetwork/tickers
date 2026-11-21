package com.minecraftcitiesnetwork.tickers.network;

import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * Where an online player is, and what they are there.
 *
 * @param staff  whether they held the staff permission when last checked
 * @param tier   their staff tier, if they have one
 * @param onDuty whether they are taking tickets; always true for non-staff
 */
public record PresenceEntry(@NotNull String server, boolean staff, @NotNull Optional<String> tier, boolean onDuty) {
}
