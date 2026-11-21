package com.minecraftcitiesnetwork.tickers.collab;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** One mentorship: the mentor may join the mentee's tickets. It does not work the other way round. */
public record MentorshipEntry(@NotNull UUID mentor, @NotNull UUID mentee) {
}
