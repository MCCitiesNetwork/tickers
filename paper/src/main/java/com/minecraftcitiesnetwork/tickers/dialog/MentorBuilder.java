package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.collab.MentorshipEntry;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.Names;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Builds the mentor dialog from the mentorships that are set up. */
public final class MentorBuilder {

    private final MessageContainer messages;

    public MentorBuilder(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    public @NotNull MentorModel build(@NotNull List<MentorshipEntry> mentorships,
                                      @NotNull Map<UUID, Optional<String>> names) {
        List<MentorRow> rows = mentorships.stream().map(entry -> {
            String mentor = Names.display(entry.mentor(), names);
            String mentee = Names.display(entry.mentee(), names);
            return new MentorRow(entry.mentor(), entry.mentee(), mentor, mentee,
                    this.messages.messageFor(MessageKeys.MENTOR_DIALOG_ROW, MessageContainer.value("mentor", mentor),
                            MessageContainer.value("mentee", mentee)));
        }).toList();
        return new MentorModel(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_TITLE), this.messages.messageFor(
                rows.isEmpty() ? MessageKeys.MENTOR_DIALOG_EMPTY : MessageKeys.MENTOR_DIALOG_BODY), rows);
    }
}
