package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.config.DescriptionSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;

/**
 * Checks a description on the server. A dialog's own length limit is enforced only by the
 * client, so it cannot be trusted.
 */
public final class DescriptionRules {

    private final AtomicReference<TicketSettings> settings;

    public DescriptionRules(@NotNull AtomicReference<TicketSettings> settings) {
        this.settings = settings;
    }

    /** The message key of the first broken rule, or empty when the text is acceptable. */
    public @NotNull Optional<String> problem(@NotNull String raw, boolean required) {
        String cleaned = clean(raw);
        DescriptionSettings limits = this.settings.get().description();
        if (cleaned.isEmpty()) {
            return required ? Optional.of(MessageKeys.OPEN_DESCRIPTION_REQUIRED) : Optional.empty();
        }
        if (cleaned.length() > limits.maxLength()) {
            return Optional.of(MessageKeys.OPEN_DESCRIPTION_TOO_LONG);
        }
        if (cleaned.lines().count() > limits.maxLines()) {
            return Optional.of(MessageKeys.OPEN_TOO_MANY_LINES);
        }
        return Optional.empty();
    }

    /** Trims the text and each line's trailing space, and turns Windows line endings into plain ones. */
    public @NotNull String clean(@NotNull String raw) {
        return raw.replace("\r\n", "\n").replace('\r', '\n').lines()
                .map(String::stripTrailing)
                .reduce((first, second) -> first + "\n" + second)
                .orElse("")
                .strip();
    }
}
