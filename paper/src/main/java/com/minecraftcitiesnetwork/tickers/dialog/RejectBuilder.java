package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import org.jetbrains.annotations.NotNull;

/** Builds the reject dialog from the configured preset reasons. */
public final class RejectBuilder {

    private final MessageContainer messages;

    public RejectBuilder(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    public @NotNull RejectModel build(long ticketId, @NotNull TicketSettings settings) {
        return new RejectModel(ticketId, this.messages.messageFor(MessageKeys.DIALOG_REJECT_TITLE),
                settings.rejectReasons(), this.messages.messageFor(MessageKeys.DIALOG_REJECT_CUSTOM_LABEL),
                this.messages.messageFor(MessageKeys.DIALOG_REJECT_CUSTOM_SUBMIT));
    }
}
