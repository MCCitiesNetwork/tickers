package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** One staff member a ticket can be escalated to, as a button. */
public record EscalateRow(@NotNull UUID staff, @NotNull Component label) {
}
