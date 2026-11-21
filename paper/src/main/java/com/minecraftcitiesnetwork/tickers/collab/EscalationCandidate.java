package com.minecraftcitiesnetwork.tickers.collab;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A staff member a ticket could be escalated to right now, and the server they are on. */
public record EscalationCandidate(@NotNull UUID staff, @NotNull String server) {
}
