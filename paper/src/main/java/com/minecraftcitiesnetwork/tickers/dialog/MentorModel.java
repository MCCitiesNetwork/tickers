package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The dialog for setting up who mentors whom: the mentorships there are, and two boxes to add one. */
public record MentorModel(@NotNull Component title, @NotNull Component body, @NotNull List<MentorRow> rows) {

    public MentorModel {
        rows = List.copyOf(rows);
    }
}
