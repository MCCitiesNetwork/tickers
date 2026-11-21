package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The dialog a lead picks who to escalate their ticket to. It always has at least one row. */
public record EscalateModel(@NotNull Component title, @NotNull Component body, @NotNull List<EscalateRow> rows) {

    public EscalateModel {
        rows = List.copyOf(rows);
    }
}
