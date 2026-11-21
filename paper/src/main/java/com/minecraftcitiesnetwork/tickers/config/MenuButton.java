package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * One button of the help menu.
 *
 * @param label      MiniMessage
 * @param tooltip    MiniMessage, shown on hover; may be empty
 * @param permission when present, only players holding it see the button
 */
public record MenuButton(@NotNull String label, @NotNull String tooltip, @NotNull Optional<String> permission,
                         @NotNull List<MenuAction> actions) {

    public MenuButton {
        actions = List.copyOf(actions);
    }
}
