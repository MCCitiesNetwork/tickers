package com.minecraftcitiesnetwork.tickers.dialog;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * One input of a ticket form.
 *
 * @param initial what the input starts with: what the player typed before, when the form is shown again
 */
public record FormField(@NotNull String key, @NotNull Component label, @NotNull Kind kind, boolean required,
                        @NotNull String initial) {

    public enum Kind {
        /** Free text over several lines. */
        TEXT,
        /** A player's name, on one line. */
        PLAYER
    }
}
