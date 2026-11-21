package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * Something staff can buy with shop points.
 *
 * @param name       MiniMessage, carrying the reward's own colour
 * @param tooltip    MiniMessage; may be empty
 * @param permission when present, only staff holding it see and may buy the reward
 * @param commands   run as the console when it is bought; {@code <player>} and {@code <uuid>} are filled in
 */
public record ShopReward(@NotNull String id, @NotNull String name, @NotNull String tooltip, long cost,
                         @NotNull Optional<String> permission, @NotNull List<String> commands) {

    public ShopReward {
        commands = List.copyOf(commands);
    }
}
