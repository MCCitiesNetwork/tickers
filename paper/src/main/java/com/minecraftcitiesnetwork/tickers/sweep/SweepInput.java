package com.minecraftcitiesnetwork.tickers.sweep;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Everything the planner needs to decide what to do about tickets being handled.
 *
 * @param present   the owners and leads of those tickets who are on the network right now
 * @param awaySince for those who are not, when they were first seen away
 */
public record SweepInput(@NotNull List<HandledTicket> handled, @NotNull Set<UUID> present,
                         @NotNull Map<UUID, Instant> awaySince, @NotNull Instant now) {
}
