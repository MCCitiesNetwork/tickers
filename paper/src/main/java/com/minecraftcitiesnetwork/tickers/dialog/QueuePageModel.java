package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** One page of the queue dialog. */
public record QueuePageModel(@NotNull Component title, @NotNull Component subtitle, @NotNull List<QueueRow> rows,
                             @NotNull Optional<Integer> previousPage, @NotNull Optional<Integer> nextPage) {

    public QueuePageModel {
        rows = List.copyOf(rows);
    }
}
