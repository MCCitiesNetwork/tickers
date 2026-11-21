package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.MenuCategory;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.type.TicketType;
import com.minecraftcitiesnetwork.tickers.type.TypeField;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/** Builds a ticket type's open form from the fields the type declares. */
public final class TicketFormBuilder {

    private final MessageContainer messages;

    public TicketFormBuilder(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    /** @param typed what the player typed last time, by field key; empty for a fresh form */
    public @NotNull TicketFormModel build(@NotNull TicketType<?> type, @NotNull String category,
                                          @NotNull HelpMenuSettings menu, @NotNull TicketSettings settings,
                                          @NotNull Map<String, String> typed) {
        boolean descriptionRequired = menu.category(category).map(MenuCategory::descriptionRequired).orElse(false);
        List<FormField> fields = new ArrayList<>();
        for (TypeField field : type.fields(descriptionRequired)) {
            String initial = typed.getOrDefault(field.key(), "");
            fields.add(switch (field) {
                case TypeField.TextField text -> new FormField(text.key(), this.messages.messageFor(text.labelKey()),
                        FormField.Kind.TEXT, text.required(), initial);
                case TypeField.PlayerField player -> new FormField(player.key(),
                        this.messages.messageFor(player.labelKey()), FormField.Kind.PLAYER, true, initial);
            });
        }
        return new TicketFormModel(menu.categoryLabel(category), type.id(), category, fields,
                settings.description().maxLength(), settings.description().maxLines());
    }
}
