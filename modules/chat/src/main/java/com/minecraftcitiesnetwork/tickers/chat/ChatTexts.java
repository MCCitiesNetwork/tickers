package com.minecraftcitiesnetwork.tickers.chat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * The chat module's config.yml.
 *
 * @param quickPrefix a message starting with this goes to ticket chat without switching; empty for none
 * @param format      how a ticket chat message looks
 */
public record ChatTexts(@NotNull String quickPrefix, @NotNull String commandName, @NotNull String format,
                        @NotNull String joined, @NotNull String left, @NotNull String switchedIn,
                        @NotNull String switchedBack, @NotNull String savedNotice, @NotNull String notMember) {

    /** @throws ConfigurateException naming the first key that is missing */
    public static @NotNull ChatTexts read(@NotNull ConfigurationNode root) throws ConfigurateException {
        String command = required(root, "command-name");
        if (!command.matches("[a-z0-9_-]+")) {
            throw new ConfigurateException("config.yml: command-name must be lower-case letters, digits, _ or -");
        }
        ConfigurationNode texts = root.node("texts");
        return new ChatTexts(root.node("quick-prefix").getString(""), command, required(root, "format"),
                required(texts, "joined"), required(texts, "left"), required(texts, "switched-in"),
                required(texts, "switched-back"), required(texts, "saved-notice"), required(texts, "not-member"));
    }

    private static @NotNull String required(@NotNull ConfigurationNode parent, @NotNull String key)
            throws ConfigurateException {
        String value = parent.node(key).getString();
        if (value == null || value.isBlank()) {
            throw new ConfigurateException("config.yml: " + key + " is missing");
        }
        return value;
    }

    /** One of the texts, with a name inserted as plain text. */
    public static @NotNull Component named(@NotNull String template, @NotNull String name) {
        return MiniMessage.miniMessage().deserialize(template, Placeholder.unparsed("name", name));
    }

    public @NotNull Component switchedInMessage() {
        return MiniMessage.miniMessage().deserialize(this.switchedIn, TagResolver.resolver(
                Placeholder.unparsed("prefix", this.quickPrefix), Placeholder.unparsed("command", this.commandName)));
    }

    public static @NotNull Component plain(@NotNull String template) {
        return MiniMessage.miniMessage().deserialize(template);
    }
}
