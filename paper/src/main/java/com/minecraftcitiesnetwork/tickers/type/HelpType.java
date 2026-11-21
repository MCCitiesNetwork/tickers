package com.minecraftcitiesnetwork.tickers.type;

import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.storage.SqlSessionWrapper;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A request for help. One open help ticket per player. */
public final class HelpType implements TicketType<HelpDetails> {

    public static final String ID = "help";
    public static final String DESCRIPTION_FIELD = "description";

    private final DescriptionRules rules;

    HelpType(@NotNull DescriptionRules rules) {
        this.rules = rules;
    }

    @Override
    public @NotNull String id() {
        return ID;
    }

    @Override
    public @NotNull List<TypeField> fields(boolean descriptionRequired) {
        return List.of(new TypeField.TextField(DESCRIPTION_FIELD, MessageKeys.DIALOG_DESCRIPTION_LABEL,
                descriptionRequired));
    }

    @Override
    public @NotNull Validation<HelpDetails> validate(@NotNull OpenRequest request) {
        String raw = request.text().getOrDefault(DESCRIPTION_FIELD, "");
        Optional<String> problem = this.rules.problem(raw, request.descriptionRequired());
        if (problem.isPresent()) {
            return new Validation.Invalid<>(problem.get());
        }
        return new Validation.Valid<>(new HelpDetails(), this.rules.clean(raw));
    }

    @Override
    public @NotNull Optional<String> limitKey(@NotNull UUID owner, @NotNull HelpDetails details) {
        return Optional.of(ID + ":" + owner);
    }

    @Override
    public @NotNull String alreadyOpenKey() {
        return MessageKeys.HELP_ALREADY_OPEN;
    }

    @Override
    public void insertDetails(@NotNull SqlSessionWrapper session, long ticketId, @NotNull HelpDetails details) {
        // A help ticket has no details of its own.
    }

    @Override
    public @NotNull Optional<HelpDetails> loadDetails(@NotNull SqlSessionWrapper session, long ticketId) {
        return Optional.of(new HelpDetails());
    }

    @Override
    public @NotNull Map<String, String> eventData(@NotNull HelpDetails details) {
        return Map.of();
    }
}
