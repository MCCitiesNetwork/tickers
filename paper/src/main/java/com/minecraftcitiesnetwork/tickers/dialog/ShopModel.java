package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The shop as one staff member sees it: the rewards they may buy, and their balance. */
public record ShopModel(@NotNull Component title, @NotNull Component subtitle, @NotNull List<ShopRow> rows) {

    public ShopModel {
        rows = List.copyOf(rows);
    }
}
