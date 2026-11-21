package com.minecraftcitiesnetwork.tickers.type;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** What a report adds to a ticket: the player being reported. */
public record ReportDetails(@NotNull UUID reported) {
}
