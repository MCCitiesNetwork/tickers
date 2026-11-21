package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The dialog a player fills in to open a ticket of one type, under one category. */
public record TicketFormModel(@NotNull Component title, @NotNull String type, @NotNull String category,
                              @NotNull List<FormField> fields, int maxLength, int maxLines) {

    public TicketFormModel {
        fields = List.copyOf(fields);
    }
}
