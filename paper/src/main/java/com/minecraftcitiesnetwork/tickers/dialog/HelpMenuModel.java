package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.config.MenuButton;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** The help menu as one player sees it: only the buttons they may use. */
public record HelpMenuModel(@NotNull String title, @NotNull List<String> intro, int columns, int width,
                            @NotNull List<MenuButton> buttons, @NotNull String closeLabel,
                            @NotNull String otherLabel, @NotNull String otherPlaceholder,
                            int otherMaxLength, int otherMaxLines) {

    public HelpMenuModel {
        intro = List.copyOf(intro);
        buttons = List.copyOf(buttons);
    }
}
