package com.minecraftcitiesnetwork.tickers.webhooks;

import java.net.URI;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * One configured webhook.
 *
 * @param url    where to post; empty when the webhook is switched off
 * @param events the events it wants
 */
public record Webhook(@NotNull String name, @NotNull Optional<URI> url, @NotNull Set<String> events) {

    public Webhook {
        events = Set.copyOf(events);
    }
}
