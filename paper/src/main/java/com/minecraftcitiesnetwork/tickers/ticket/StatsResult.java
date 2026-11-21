package com.minecraftcitiesnetwork.tickers.ticket;

import java.util.OptionalInt;
import org.jetbrains.annotations.NotNull;

/**
 * Network-wide ticket counts.
 *
 * @param inProgress          tickets being handled, including those on hold
 * @param satisfactionPercent thumbs up as a share of all ratings; empty while there are none
 */
public record StatsResult(int waiting, int inProgress, int awaitingFeedback, int finishedToday,
                          int finishedAllTime, @NotNull OptionalInt satisfactionPercent) {
}
