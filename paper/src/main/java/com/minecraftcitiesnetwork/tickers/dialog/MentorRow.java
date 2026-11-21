package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** One mentorship, as a button that removes it. The names are kept for the reply after removing. */
public record MentorRow(@NotNull UUID mentor, @NotNull UUID mentee, @NotNull String mentorName,
                        @NotNull String menteeName, @NotNull Component label) {
}
