package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.collab.EscalationOptions;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.Names;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** Builds the escalate dialog from the staff who are free to take the ticket. */
public final class EscalateBuilder {

    private final MessageContainer messages;

    public EscalateBuilder(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    /** @param tierLabel how the tier the ticket would go up to is shown */
    public @NotNull EscalateModel build(@NotNull EscalationOptions.Available available, @NotNull Component tierLabel,
                                        @NotNull Map<UUID, Optional<String>> names) {
        List<EscalateRow> rows = available.candidates().stream()
                .map(candidate -> new EscalateRow(candidate.staff(), this.messages.messageFor(
                        MessageKeys.ESCALATE_CANDIDATE,
                        MessageContainer.value("staff", Names.display(candidate.staff(), names)),
                        MessageContainer.value("server", candidate.server()))))
                .toList();
        return new EscalateModel(this.messages.messageFor(MessageKeys.ESCALATE_TITLE),
                this.messages.messageFor(MessageKeys.ESCALATE_BODY, MessageContainer.markup("tier", tierLabel),
                        MessageContainer.value("owner", Names.display(available.ticket().owner(), names))), rows);
    }
}
