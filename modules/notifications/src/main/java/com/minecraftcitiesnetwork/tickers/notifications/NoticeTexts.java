package com.minecraftcitiesnetwork.tickers.notifications;

import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * The wording of each notification, from the module's config.yml.
 *
 * @param expirySeconds how long a new-ticket notification lasts if nobody claims the ticket
 */
public record NoticeTexts(long expirySeconds, @NotNull Map<String, Text> texts) {

    /** One notification's title and body, as the server owner's MiniMessage. */
    public record Text(@NotNull String title, @NotNull String body) {
    }

    /** A notification as it is shown. */
    public record Rendered(@NotNull Component title, @NotNull Component body) {
    }

    private static final long DEFAULT_EXPIRY_SECONDS = 3600;

    public NoticeTexts {
        texts = Map.copyOf(texts);
    }

    /** @throws ConfigurateException naming the first text that is missing its title or body */
    public static @NotNull NoticeTexts read(@NotNull ConfigurationNode root) throws ConfigurateException {
        Map<String, Text> texts = new HashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("texts").childrenMap().entrySet()) {
            String title = entry.getValue().node("title").getString();
            String body = entry.getValue().node("body").getString();
            if (title == null || body == null) {
                throw new ConfigurateException("config.yml: texts." + entry.getKey() + " needs a title and a body");
            }
            texts.put(String.valueOf(entry.getKey()), new Text(title, body));
        }
        long expiry = root.node("new-ticket-expiry-seconds").getLong(DEFAULT_EXPIRY_SECONDS);
        return new NoticeTexts(expiry > 0 ? expiry : DEFAULT_EXPIRY_SECONDS, texts);
    }

    /**
     * The notice in the configured wording. Only the template is parsed: every value is inserted
     * as plain text, because some were typed by players. A text the config no longer has is shown
     * by its name, so an old stored notification still shows something.
     */
    public @NotNull Rendered render(@NotNull TicketNotice notice) {
        Text text = this.texts.get(notice.text());
        if (text == null) {
            return new Rendered(Component.text(notice.text()), Component.empty());
        }
        TagResolver[] values = notice.values().entrySet().stream()
                .map(entry -> Placeholder.unparsed(entry.getKey(), entry.getValue())).toArray(TagResolver[]::new);
        return new Rendered(MiniMessage.miniMessage().deserialize(text.title(), values),
                MiniMessage.miniMessage().deserialize(text.body(), values));
    }
}
