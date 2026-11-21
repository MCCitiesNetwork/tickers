package com.minecraftcitiesnetwork.tickers.dialog;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * One ticket in the queue dialog.
 *
 * @param canClaim false for a suspended ticket, which keeps its place but cannot be taken
 */
public record QueueRow(long ticketId, @NotNull Component label, @NotNull Component tooltip, boolean canClaim) {
}
