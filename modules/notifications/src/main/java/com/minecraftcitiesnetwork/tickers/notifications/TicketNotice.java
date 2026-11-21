package com.minecraftcitiesnetwork.tickers.notifications;

import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * What one notification is about. This is what is stored, as JSON, so it holds only text: the
 * wording is applied when it is shown, from the config as it is then.
 *
 * @param text   which text of the config to use, such as {@code opened}
 * @param values the values for its placeholders. Some were typed by a player and are never parsed.
 */
public record TicketNotice(@NotNull String text, @NotNull Map<String, String> values) {

    public TicketNotice {
        values = Map.copyOf(values);
    }
}
