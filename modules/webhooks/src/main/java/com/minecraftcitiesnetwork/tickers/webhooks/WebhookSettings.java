package com.minecraftcitiesnetwork.tickers.webhooks;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * The webhooks module's config.yml. Webhooks are named by the server owner, so it is read by hand.
 *
 * @param templates the JSON body posted for each event
 */
public record WebhookSettings(@NotNull List<Webhook> webhooks, @NotNull Map<String, String> templates) {

    /** Every event a webhook can ask for. */
    public static final Set<String> EVENTS = Set.of("opened", "claimed", "cancelled", "rejected", "dropped", "closed",
            "removed", "transferred", "escalated");

    public WebhookSettings {
        webhooks = List.copyOf(webhooks);
        templates = Map.copyOf(templates);
    }

    /** @throws ConfigurateException naming the first entry that is wrong */
    public static @NotNull WebhookSettings read(@NotNull ConfigurationNode root) throws ConfigurateException {
        Map<String, String> templates = new HashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("templates").childrenMap().entrySet()) {
            templates.put(String.valueOf(entry.getKey()), entry.getValue().getString(""));
        }
        List<Webhook> webhooks = new ArrayList<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("webhooks").childrenMap().entrySet()) {
            String name = String.valueOf(entry.getKey());
            String path = "config.yml: webhooks." + name;
            Set<String> events = new HashSet<>();
            for (ConfigurationNode event : entry.getValue().node("events").childrenList()) {
                String id = event.getString("");
                if (!EVENTS.contains(id)) {
                    throw new ConfigurateException(path + ".events: \"" + id + "\" is not an event. Use one of "
                            + EVENTS.stream().sorted().toList());
                }
                if (!templates.containsKey(id)) {
                    throw new ConfigurateException(path + ".events lists " + id + ", but templates." + id
                            + " is missing");
                }
                events.add(id);
            }
            webhooks.add(new Webhook(name, url(path, entry.getValue().node("url").getString("").trim()), events));
        }
        return new WebhookSettings(webhooks, templates);
    }

    private static @NotNull Optional<URI> url(@NotNull String path, @NotNull String raw) throws ConfigurateException {
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(raw);
            if (uri.getHost() == null || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                throw new ConfigurateException(path + ".url must start with https://");
            }
            return Optional.of(uri);
        } catch (URISyntaxException ex) {
            throw new ConfigurateException(path + ".url is not a valid address", ex);
        }
    }
}
