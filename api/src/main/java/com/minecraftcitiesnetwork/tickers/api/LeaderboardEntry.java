package com.minecraftcitiesnetwork.tickers.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One place on the leaderboard.
 *
 * @param name  the staff member's current name, or a short form of their UUID if it is unknown
 * @param total tickets they resolved or rejected
 */
public record LeaderboardEntry(@NotNull UUID staff, @NotNull String name, int total) {
}
