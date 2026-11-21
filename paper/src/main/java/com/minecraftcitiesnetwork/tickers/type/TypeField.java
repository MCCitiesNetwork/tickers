package com.minecraftcitiesnetwork.tickers.type;

import org.jetbrains.annotations.NotNull;

/** One input on a ticket type's open dialog. */
public sealed interface TypeField permits TypeField.TextField, TypeField.PlayerField {

    /** The key the typed value is submitted under. */
    @NotNull String key();

    /** The message key of the field's label. */
    @NotNull String labelKey();

    /** Free text, such as the description. */
    record TextField(@NotNull String key, @NotNull String labelKey, boolean required) implements TypeField {
    }

    /** A player's name. The host resolves it to a UUID before the type validates the request. */
    record PlayerField(@NotNull String key, @NotNull String labelKey) implements TypeField {
    }
}
