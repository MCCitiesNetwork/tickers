package com.minecraftcitiesnetwork.tickers.dialog;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** A yes-or-no question asked before something that cannot be undone. */
public record ConfirmModel(@NotNull Component title, @NotNull Component body, @NotNull Component confirmLabel,
                           @NotNull Component cancelLabel) {
}
