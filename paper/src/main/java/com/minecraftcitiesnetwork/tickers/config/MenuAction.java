package com.minecraftcitiesnetwork.tickers.config;

import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** One thing a help-menu button does. A button runs its actions in order. */
public sealed interface MenuAction
        permits MenuAction.Message, MenuAction.PlayerCommand, MenuAction.OpenTicket, MenuAction.SubmitOther {

    /** Sends the player a message. The text is the server owner's own MiniMessage. */
    record Message(@NotNull String miniMessage) implements MenuAction {
    }

    /** Runs a command as the player, without the leading slash. */
    record PlayerCommand(@NotNull String command) implements MenuAction {
    }

    /** Opens the dialog of a ticket type, under a category. */
    record OpenTicket(@NotNull String type, @NotNull Optional<String> category) implements MenuAction {
    }

    /** Opens a help ticket from the menu's own "other" text box. */
    record SubmitOther() implements MenuAction {
    }
}
