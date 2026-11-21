package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The dialog staff pick a rejection reason from. Preset reasons are plain text, shown as typed. */
public record RejectModel(long ticketId, @NotNull Component title, @NotNull List<String> presetReasons,
                          @NotNull Component customLabel, @NotNull Component customSubmit) {

    public RejectModel {
        presetReasons = List.copyOf(presetReasons);
    }
}
